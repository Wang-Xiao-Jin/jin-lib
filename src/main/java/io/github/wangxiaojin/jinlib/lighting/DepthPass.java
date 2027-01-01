package io.github.wangxiaojin.jinlib.lighting;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL;
import org.lwjgl.system.MemoryStack;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.function.ToDoubleFunction;

import static org.lwjgl.opengl.GL32C.*;
import static org.lwjgl.opengl.GL33C.GL_SAMPLER_BINDING;
import static org.lwjgl.opengl.GL33C.glBindSampler;

/** OpenGL 3.2 世界深度补光。每个上下文创建一个实例，仅在渲染线程使用。 */
public final class DepthPass implements AutoCloseable {
	private static final String VERTEX = """
			#version 150
			out vec2 uv;
			void main() {
			    uv = vec2((gl_VertexID << 1) & 2, gl_VertexID & 2);
			    gl_Position = vec4(uv * 2.0 - 1.0, 0.0, 1.0);
			}
			""";
	private final float[] data = new float[DynamicLights.MAX_LIGHTS * 12];
	private final Matrix4f inverse = new Matrix4f();
	private int program;
	private int vao;
	private int output;
	private int scratch;
	private int copy;
	private int width;
	private int height;

	/** 输入为已完成不透明绘制的颜色与深度纹理，矩阵为投影乘相机旋转，不能再含相机平移。 */
	public record Target(int color, int depth, int width, int height, Matrix4fc viewProjection, boolean zeroToOne) {}

	/** 无可见光时不分配 GPU 资源。exposure 接收世界坐标并返回 0 到 1 的环境系数。 */
	public boolean render(DynamicLights lights, Target target, Vec3 eye, double now, ToDoubleFunction<Vec3> exposure) {
		if (target.color <= 0 || target.depth <= 0 || target.width <= 0 || target.height <= 0) return false;
		int count = lights.pack(data, eye, now, exposure);
		if (count == 0) return false;
		inverse.set(target.viewProjection).invert();
		if (!inverse.isFinite()) return false;
		try (MemoryStack stack = MemoryStack.stackPush(); State state = new State(stack)) {
			if (program == 0) {
				init();
			}
			prepare(target);
			glUseProgram(program);
			glBindVertexArray(vao);
			glUniform1i(glGetUniformLocation(program, "sceneColor"), 0);
			glUniform1i(glGetUniformLocation(program, "sceneDepth"), 1);
			glUniform1i(glGetUniformLocation(program, "zeroToOne"), target.zeroToOne ? 1 : 0);
			glUniform1i(glGetUniformLocation(program, "lightCount"), count);
			glUniformMatrix4fv(glGetUniformLocation(program, "inverseViewProjection"), false, inverse.get(stack.mallocFloat(16)));
			glUniform4fv(glGetUniformLocation(program, "data[0]"), data);
			glActiveTexture(GL_TEXTURE0);
			glBindTexture(GL_TEXTURE_2D, target.color);
			glActiveTexture(GL_TEXTURE1);
			glBindTexture(GL_TEXTURE_2D, target.depth);
			glViewport(0, 0, width, height);
			glDrawArrays(GL_TRIANGLES, 0, 3);
			glBindFramebuffer(GL_READ_FRAMEBUFFER, scratch);
			glBindFramebuffer(GL_DRAW_FRAMEBUFFER, output);
			glBlitFramebuffer(0, 0, width, height, 0, 0, width, height, GL_COLOR_BUFFER_BIT, GL_NEAREST);
			glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, 0, 0);
			return true;
		}
	}

	private void prepare(Target target) {
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, output);
		attach(target.color);
		glBindFramebuffer(GL_DRAW_FRAMEBUFFER, scratch);
		if (width == target.width && height == target.height) return;
		glBindTexture(GL_TEXTURE_2D, copy);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
		glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
		glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, target.width, target.height, 0, GL_RGBA, GL_UNSIGNED_BYTE, 0L);
		attach(copy);
		width = target.width;
		height = target.height;
	}

	private static void attach(int texture) {
		glFramebufferTexture2D(GL_DRAW_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0);
		if (glCheckFramebufferStatus(GL_DRAW_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) {
			throw new IllegalStateException("Incomplete light framebuffer");
		}
	}

	private void init() {
		String source;
		try (InputStream stream = DepthPass.class.getResourceAsStream("depth.frag")) {
			if (stream == null) throw new IllegalStateException("Missing depth.frag");
			source = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		int id = glCreateProgram();
		try {
			attachShader(id, GL_VERTEX_SHADER, VERTEX);
			attachShader(id, GL_FRAGMENT_SHADER, source);
			glLinkProgram(id);
			if (glGetProgrami(id, GL_LINK_STATUS) == 0) throw new IllegalStateException(glGetProgramInfoLog(id));
		} catch (RuntimeException e) {
			glDeleteProgram(id);
			throw e;
		}
		program = id;
		vao = glGenVertexArrays();
		output = glGenFramebuffers();
		scratch = glGenFramebuffers();
		copy = glGenTextures();
	}

	private static void attachShader(int program, int type, String source) {
		int shader = glCreateShader(type);
		try {
			glShaderSource(shader, source);
			glCompileShader(shader);
			if (glGetShaderi(shader, GL_COMPILE_STATUS) == 0) throw new IllegalStateException(glGetShaderInfoLog(shader));
			glAttachShader(program, shader);
		} finally {
			glDeleteShader(shader);
		}
	}

	/** 在销毁 GL 上下文前释放，重复调用安全。 */
	@Override
	public void close() {
		if (program == 0) return;
		glDeleteTextures(copy);
		glDeleteFramebuffers(output);
		glDeleteFramebuffers(scratch);
		glDeleteVertexArrays(vao);
		glDeleteProgram(program);
		program = 0;
		width = height = 0;
	}

	private static final class State implements AutoCloseable {
		private static final int[] CAPS = {GL_DEPTH_TEST, GL_BLEND, GL_CULL_FACE, GL_SCISSOR_TEST, GL_FRAMEBUFFER_SRGB, GL_STENCIL_TEST};
		private final boolean[] enabled = new boolean[CAPS.length];
		private final int active = glGetInteger(GL_ACTIVE_TEXTURE);
		private final int draw = glGetInteger(GL_DRAW_FRAMEBUFFER_BINDING);
		private final int read = glGetInteger(GL_READ_FRAMEBUFFER_BINDING);
		private final int shader = glGetInteger(GL_CURRENT_PROGRAM);
		private final int array = glGetInteger(GL_VERTEX_ARRAY_BINDING);
		private final int[] textures = new int[2];
		private final int[] samplers = new int[2];
		private final boolean separate = GL.getCapabilities().OpenGL33;
		private final IntBuffer viewport;
		private final ByteBuffer mask;

		State(MemoryStack stack) {
			viewport = stack.mallocInt(4);
			glGetIntegerv(GL_VIEWPORT, viewport);
			mask = stack.malloc(4);
			glGetBooleanv(GL_COLOR_WRITEMASK, mask);
			glColorMask(true, true, true, true);
			for (int i = 0; i < CAPS.length; i++) {
				enabled[i] = glIsEnabled(CAPS[i]);
				glDisable(CAPS[i]);
			}
			for (int i = 0; i < 2; i++) {
				glActiveTexture(GL_TEXTURE0 + i);
				textures[i] = glGetInteger(GL_TEXTURE_BINDING_2D);
				if (separate) {
					samplers[i] = glGetInteger(GL_SAMPLER_BINDING);
					glBindSampler(i, 0);
				}
			}
		}

		@Override
		public void close() {
			glBindFramebuffer(GL_DRAW_FRAMEBUFFER, draw);
			glBindFramebuffer(GL_READ_FRAMEBUFFER, read);
			glUseProgram(shader);
			glBindVertexArray(array);
			for (int i = 0; i < 2; i++) {
				glActiveTexture(GL_TEXTURE0 + i);
				glBindTexture(GL_TEXTURE_2D, textures[i]);
				if (separate) {
					glBindSampler(i, samplers[i]);
				}
			}
			glActiveTexture(active);
			glColorMask(mask.get(0) != 0, mask.get(1) != 0, mask.get(2) != 0, mask.get(3) != 0);
			glViewport(viewport.get(0), viewport.get(1), viewport.get(2), viewport.get(3));
			for (int i = 0; i < CAPS.length; i++) {
				if (enabled[i]) {
					glEnable(CAPS[i]);
				}
			}
		}
	}
}
