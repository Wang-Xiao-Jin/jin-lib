package io.github.wangxiaojin.jinlib.physics;

import org.joml.Quaternionf;

public final class PhysicsPose {
	private PhysicsPose() {}

	public static Quaternionf normalize(Quaternionf rotation) {
		float norm = rotation.lengthSquared();
		if (norm > 1E-8F && Float.isFinite(norm)) {
			rotation.normalize();
		} else {
			rotation.identity();
		}
		return rotation;
	}

	public static boolean finiteSpin(float x, float y, float z) {
		return Float.isFinite(x * x + y * y + z * z);
	}
}
