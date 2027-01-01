package io.github.wangxiaojin.jinlib.lighting;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.ToDoubleFunction;

/** 单个世界的光源。所有操作在客户端主线程执行，距离以格计，时间以游戏秒计。 */
public final class DynamicLights {
	public static final int MAX_LIGHTS = 16;
	private final List<Light> lights = new ArrayList<>();
	private int budget = MAX_LIGHTS;
	private @Nullable PixelGrid grid;

	/** 将网格应用于当前场景。传 null 恢复连续采样。 */
	public void pixelGrid(@Nullable PixelGrid value) {
		grid = value;
	}

	/** 给外部着色器写入器的逐帧快照。每盏灯占三个 vec4，空帧也通知后端清理。 */
	public void submitFrame(Vec3 eye, double now, ToDoubleFunction<Vec3> exposure, FrameWriter writer) {
		float[] frame = new float[MAX_LIGHTS * 12];
		int count = pack(frame, eye, now, exposure);
		writer.write(count, frame);
	}

	/** color 为 0xRRGGBB。level、volume 分别控制表面亮度和空气散射。 */
	public record Profile(double radius, double level, double volume, double duration, int color, boolean flicker) {
		public Profile {
			if (!(radius > 0 && duration > 0 && Double.isFinite(radius + duration)
					&& level >= 0 && level <= 1 && volume >= 0 && volume <= 1)) {
				throw new IllegalArgumentException("Invalid light profile");
			}
		}
	}

	private record Beam(Vec3 axis, double length, double start, double end, double softness) {
		private Beam {
			if (!(length > 0 && start >= 0 && end > 0 && Double.isFinite(length + start + end)
					&& softness >= 0 && softness <= 1 && Math.abs(axis.lengthSqr() - 1) < 1e-5)) {
				throw new IllegalArgumentException("Invalid beam geometry");
			}
		}
	}

	private record Light(@Nullable Object owner, Profile profile, Vec3 pos, double updated, @Nullable Beam beam) {
		double intensity(double now) {
			double hold = owner == null ? .25 : .65;
			double t = clamp(((now - updated) / profile.duration - hold) / (1 - hold), 0, 1);
			double value = profile.level * (1 - t * t * (3 - 2 * t));
			if (!profile.flicker) return value;
			double phase = pos.x * 1.7 + pos.z * 2.3;
			return value * (.94 + .04 * Math.sin(18.7 * now + phase) + .02 * Math.sin(31.1 * now - phase));
		}

		double priority(Vec3 eye) {
			double range = profile.radius + (beam == null ? 0 : beam.length + beam.end);
			double d = pos.distanceToSqr(eye);
			return d > (32 + range) * (32 + range) ? 0 : profile.level * range / (16 + d);
		}
	}

	/** 同一个 owner 每次刷新位置与寿命。传 null 时每次创建独立的短时光源。 */
	public void add(@Nullable Object owner, Profile profile, Vec3 position, double now) {
		submit(new Light(owner, profile, position, now, null));
	}

	/** 从 start 到 end 的圆柱形光束，width 为直径。 */
	public void ray(@Nullable Object owner, Profile profile, Vec3 start, Vec3 end, double width, double softness, double now) {
		Vec3 delta = end.subtract(start);
		submit(new Light(owner, profile, start, now, new Beam(delta.normalize(), delta.length(), width / 2, width / 2, softness)));
	}

	/** 锥形射灯，angle 为完整锥角，单位度。 */
	public void spot(@Nullable Object owner, Profile profile, Vec3 origin, Vec3 direction,
					 double length, double angle, double softness, double now) {
		if (!(angle > 0 && angle < 180)) throw new IllegalArgumentException("Invalid cone angle");
		double end = length * Math.tan(Math.toRadians(angle / 2));
		submit(new Light(owner, profile, origin, now, new Beam(direction.normalize(), length, 0, end, softness)));
	}

	private void submit(Light light) {
		if (budget == 0) return;
		if (!Double.isFinite(light.updated) || !Double.isFinite(light.pos.lengthSqr())) {
			throw new IllegalArgumentException("Non-finite light");
		}
		if (light.owner != null) {
			stop(light.owner);
		}
		if (lights.size() >= MAX_LIGHTS * 8) {
			lights.remove(0);
		}
		lights.add(light);
	}

	/** 停止由指定稳定标识持有的光源。 */
	public void stop(Object owner) {
		lights.removeIf(light -> owner.equals(light.owner));
	}

	/** 设置本帧最多参与合成的光源数。0 同时释放所有光源。 */
	public void budget(int limit) {
		if (limit < 0 || limit > MAX_LIGHTS) throw new IllegalArgumentException("Light budget outside 0..16");
		budget = limit;
		if (limit == 0) {
			clear();
		}
	}

	/** 切换世界或退出时释放所有宿主引用。 */
	public void clear() {
		lights.clear();
	}

	/** 清理已结束的光源，不依赖渲染帧率。 */
	public void expire(double now) {
		lights.removeIf(light -> now - light.updated >= light.profile.duration);
	}

	int pack(float[] out, Vec3 eye, double now, ToDoubleFunction<Vec3> exposure) {
		expire(now);
		if (lights.isEmpty()) return 0;
		List<Light> visible = new ArrayList<>();
		for (Light light : lights) {
			if (light.priority(eye) > 0) {
				visible.add(light);
			}
		}
		visible.sort(Comparator.comparingDouble((Light light) -> light.priority(eye)).reversed());
		int count = Math.min(visible.size(), budget);
		double[] gains = new double[count];
		for (int i = 0; i < count; i++) {
			Light light = visible.get(i);
			gains[i] = light.intensity(now) * clamp(exposure.applyAsDouble(light.pos), 0, 1);
		}
		for (int i = 0; i < count; i++) {
			Light light = visible.get(i);
			double total = gains[i];
			for (int k = 0; k < count; k++) {
				if (i == k) continue;
				Light other = visible.get(k);
				double r = Math.min(light.profile.radius, other.profile.radius);
				double overlap = Math.max(0, 1 - light.pos.distanceToSqr(other.pos) / (r * r));
				total += gains[k] * overlap * overlap;
			}
			write(out, i * 12, light, eye, gains[i] / (1 + .9 * Math.max(0, total - 1)));
		}
		return count;
	}

	private void write(float[] out, int i, Light light, Vec3 eye, double gain) {
		Profile profile = light.profile;
		Beam beam = light.beam;
		out[i] = (float) (light.pos.x - eye.x);
		out[i + 1] = (float) (light.pos.y - eye.y);
		out[i + 2] = (float) (light.pos.z - eye.z);
		out[i + 3] = (float) (beam == null ? profile.radius : -beam.length);
		out[i + 4] = beam == null ? 0 : (float) beam.axis.x;
		out[i + 5] = beam == null ? 0 : (float) beam.axis.y;
		out[i + 6] = beam == null ? 0 : (float) beam.axis.z;
		out[i + 7] = beam == null ? 0 : (float) beam.start;
		out[i + 8] = Math.round(gain * 63) * 262144 + channel(profile.color >> 16) * 4096
				+ channel(profile.color >> 8) * 64 + channel(profile.color);
		out[i + 9] = beam == null ? 0 : (float) (1 - beam.softness);
		out[i + 10] = (float) profile.volume;
		out[i + 11] = beam == null ? 0 : (float) beam.end;
		if (grid != null) {
			double span = beam == null ? 2 * profile.radius : beam.start > 0 ? beam.length : 2 * beam.end;
			grid.encode(out, i, light.pos, eye, span, profile.volume);
		}
	}

	private static double clamp(double value, double min, double max) {
		return Math.min(max, Math.max(min, value));
	}

	private static int channel(int bits) {
		return Math.round((bits & 255) * 63f / 255);
	}

	@FunctionalInterface
	public interface FrameWriter {
		void write(int count, float[] frame);
	}
}
