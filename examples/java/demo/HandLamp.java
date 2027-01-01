package demo;

import io.github.wangxiaojin.jinlib.client.HeldItem;
import io.github.wangxiaojin.jinlib.client.HeldParticle;
import io.github.wangxiaojin.jinlib.client.HeldPose;
import io.github.wangxiaojin.jinlib.lighting.Daylight;
import io.github.wangxiaojin.jinlib.lighting.DynamicLights;
import io.github.wangxiaojin.jinlib.lighting.PixelGrid;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.function.Consumer;

/** emitter 由当前视角的渲染批次提供。传入手部矩阵后调用 draw。 */
public class HandLamp {
	public static HeldItem<String> bind(Consumer<Matrix4f> model, HeldParticle.Emitter emitter) {
		HeldItem<String> bindings = new HeldItem<>();
		HeldParticle particle = new HeldParticle(emitter);
		HeldPose grip = new HeldPose(Vec3.ZERO, new Vec3(8, 4, 8), 0, 0, 0, 1);
		for (HeldItem.View view : HeldItem.View.values()) {
			bindings.bind("demo:lamp", view, grip, model, new Vec3(8, 14, 8), particle);
		}
		return bindings;
	}

	public static void light(DynamicLights lights, Object owner, Vec3 tip, double seconds) {
		lights.pixelGrid(new PixelGrid(16, false, true, false));
		lights.add(owner, new DynamicLights.Profile(5, .8, .1, .2, 0xffc070, true), tip, seconds);
	}

	public static void export(DynamicLights lights, Vec3 eye, double seconds, Daylight sky,
							  long ticks, DynamicLights.FrameWriter writer) {
		lights.submitFrame(eye, seconds, sky.update(seconds, ticks, true), writer);
	}
}
