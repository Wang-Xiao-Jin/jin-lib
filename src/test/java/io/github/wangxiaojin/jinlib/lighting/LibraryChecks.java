package io.github.wangxiaojin.jinlib.lighting;

import demo.Crate;
import io.github.wangxiaojin.jinlib.client.ClientChecks;
import io.github.wangxiaojin.jinlib.physics.WorldChecks;
import io.github.wangxiaojin.jinlib.physics.OrientedBox;
import io.github.wangxiaojin.jinlib.physics.ContactManifold;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** 无世界依赖的回归检查，验证三端同一份数值契约。 */
public class LibraryChecks {
	public static void main(String[] args) {
		if (DepthPass.class.getResource("depth.frag") == null) throw new AssertionError("Missing shader");
		checkLight();
		checkPhysics();
		WorldChecks.run();
		ClientChecks.run();
		System.out.println("Verified point/beam/spot, lifetime, overlap, budget, sweep, inertia, compound shape and contacts");
	}

	private static void checkLight() {
		DynamicLights scene = new DynamicLights();
		DynamicLights.Profile lamp = new DynamicLights.Profile(5, 1, .2, .5, 0xff0000, false);
		float[] data = new float[192];
		Vec3 p = new Vec3(1, 2, 3);
		scene.add("lamp", lamp, Vec3.ZERO, 0);
		scene.add("lamp", lamp, p, 0);
		expect(scene.pack(data, p, 0, pos -> 1) == 1 && data[0] == 0 && data[3] == 5);
		expect(data[8] == 63 * 262144 + 63 * 4096);
		scene.add(null, lamp, p, 0);
		expect(scene.pack(data, p, 0, pos -> 1) == 2 && data[8] < 40 * 262144);
		scene.stop("lamp");
		expect(scene.pack(data, p, .45, pos -> 1) == 1 && data[8] < 10 * 262144);
		expect(scene.pack(data, p, .51, pos -> 1) == 0);
		scene.ray("r", lamp, Vec3.ZERO, p, .2, .25, 1);
		scene.spot("s", lamp, Vec3.ZERO, p, 5, 60, .5, 1);
		expect(scene.pack(data, Vec3.ZERO, 1, pos -> 1) == 2 && data[3] < 0 && data[15] < 0);
		scene.budget(1);
		expect(scene.pack(data, Vec3.ZERO, 1, pos -> 1) == 1);
		scene.budget(0);
		expect(scene.pack(data, Vec3.ZERO, 1, pos -> 1) == 0);
	}

	private static void checkPhysics() {
		AABB unit = new AABB(0, 0, 0, 1, 1, 1);
		OrientedBox box = OrientedBox.fromAabb(unit);
		expect(Math.abs(Crate.travel(unit, unit.move(2, 0, 0), new Vec3(4, 0, 0)) - .25) < .001);
		expect(Crate.spin(box, new Vec3(.5, 1, .5), new Vec3(1, 0, 0)).z < 0);
		OrientedBox left = OrientedBox.fromAabb(new AABB(0, 0, 0, .1, 1, 1));
		OrientedBox right = left.move(new Vec3(.9, 0, 0));
		expect(!box.withParts(List.of(left, right)).intersects(OrientedBox.fromAabb(unit.deflate(.2))));
		expect(!ContactManifold.points(box, box.move(new Vec3(0, -.99, 0)), new Vec3(0, 1, 0)).isEmpty());
	}

	private static void expect(boolean ok) {
		if (!ok) throw new AssertionError();
	}
}
