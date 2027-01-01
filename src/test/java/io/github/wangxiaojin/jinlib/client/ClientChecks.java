package io.github.wangxiaojin.jinlib.client;

import io.github.wangxiaojin.jinlib.lighting.Daylight;
import io.github.wangxiaojin.jinlib.lighting.DynamicLights;
import io.github.wangxiaojin.jinlib.lighting.PixelGrid;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.OptionalInt;

public final class ClientChecks {
	private ClientChecks() {}

	public static void run() {
		daylight();
		grid();
		hands();
		camera();
		System.out.println("Verified daylight, world/light grids, shader writer, held poses, emitters and camera");
	}

	private static void daylight() {
		int[] calls = {0};
		Daylight sky = new Daylight((x, z) -> {
			calls[0]++;
			return x < 0 ? OptionalInt.empty() : OptionalInt.of(2);
		});
		sky.update(0, 6000, true);
		check(sky.applyAsDouble(new Vec3(0, 2, 0)) == .4);
		check(sky.applyAsDouble(Vec3.ZERO) == 1 && calls[0] == 1);
		check(sky.applyAsDouble(new Vec3(-.1, 10, 0)) == 1);
		check(sky.update(.5, 18000, true).applyAsDouble(new Vec3(0, 4, 0)) == 1);
		check(sky.update(.5, 6000, false).applyAsDouble(new Vec3(0, 4, 0)) == 1);
		sky.reset();
		check(sky.update(0, 6000, true).applyAsDouble(new Vec3(0, 4, 0)) == .4);
	}

	private static void grid() {
		DynamicLights scene = new DynamicLights();
		var lamp = new DynamicLights.Profile(4, 1, 1, 1, 0xffffff, false);
		Vec3 origin = new Vec3(-.125, 0, 0);
		scene.add("p", lamp, origin, 0);
		scene.pixelGrid(new PixelGrid(4, false, true, false));
		for (int eye = -1; eye <= 1; eye++) {
			Vec3 camera = new Vec3(eye, 0, 0);
			scene.submitFrame(camera, 0, p -> 1, (count, data) -> {
				check(count == 1 && data[0] + camera.x == -.25);
				check(data[10] == (18 * 64 + 32) * 4096 + 8 * 256);
			});
		}
		scene.pixelGrid(new PixelGrid(128, true, false, true));
		scene.submitFrame(Vec3.ZERO, 0, p -> 1, (count, data) -> check(data[0] == -.125 && data[10] == (61 * 64 + 32) * 4096));
		scene.pixelGrid(null);
		scene.submitFrame(Vec3.ZERO, 0, p -> 1, (count, data) -> check(data[10] == 1));
		scene.submitFrame(Vec3.ZERO, 2, p -> 1, (count, data) -> check(count == 0 && data[10] == 0));
	}

	private static void hands() {
		Vec3 grip = new Vec3(1, 0, 0);
		HeldPose pose = new HeldPose(new Vec3(8, 0, -16), grip, 90, 0, 0, 1);
		Matrix4f arm = new Matrix4f();
		check(HeldPose.locator(pose.matrix(arm, true), grip).distanceTo(new Vec3(-.5, 0, -1)) < 1e-6);
		int[] calls = new int[3];
		HeldParticle particle = new HeldParticle(new HeldParticle.Emitter() {
			public void draw(HeldItem.View view, Vec3 point) {
				calls[0]++;
				check(point.distanceTo(new Vec3(.5, 0, -1)) < 1e-6);
				Vec3 projected = HeldParticle.project(point, 70, 70, 2, arm).orElseThrow();
				check(projected.distanceTo(new Vec3(1, 0, -2)) < 1e-6);
			}

			public void clear() {
				calls[1]++;
			}
		});
		try (HeldItem<String> item = new HeldItem<>()) {
			for (HeldItem.View view : HeldItem.View.values()) {
				item.bind("torch", view, pose, matrix -> calls[2]++, grip, particle);
				item.draw("torch", view, false, 4, arm);
				item.draw("torch", view, false, 4, arm);
			}
			check(!item.draw("empty", HeldItem.View.FIRST_PERSON, false, 5, arm));
		}
		check(calls[0] == 2 && calls[1] == 2 && calls[2] == 4);
		check(HeldParticle.project(Vec3.ZERO, 70, 70, 2, arm).isEmpty());
	}

	private static void camera() {
		int[] calls = new int[3];
		MountCamera.Adapter adapter = new MountCamera.Adapter() {
			public void capture() {
				calls[0]++;
			}

			public void apply(MountCamera.Pose pose) {
				calls[1]++;
				check(pose.position().y == 1);
			}

			public void restore() {
				calls[2]++;
			}
		};
		try (MountCamera camera = new MountCamera(adapter, new Vec3(0, 1, 0), true)) {
			check(camera.update(Vec3.ZERO, 0, 15, true).yaw() == -165);
			check(camera.update(Vec3.ZERO, 89.9, 0, false).roll() == 180);
			check(camera.update(Vec3.ZERO, 80, 0, false).roll() == 0);
		}
		check(calls[0] == 1 && calls[1] == 3 && calls[2] == 1);
	}

	private static void check(boolean condition) {
		if (!condition) throw new AssertionError();
	}
}
