package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** 同串各节共享当前绳头。断开后在同一子步从断点向下更新。 */
public class StringContacts {
	private static final double EPSILON = 1E-8;
	private StringContacts head = this;

	public void follow(@Nullable StringContacts parent, boolean broken) {
		head = broken || parent == null ? this : parent.head;
	}

	public boolean ignores(@Nullable StringContacts other) {
		return other != null && head == other.head;
	}

	// 每一子步的相对位移通常小于球半径。高速穿越时沿最近点法线保守推进。
	public static @Nullable Vec3 separate(OrientedBox first, double firstRadius, OrientedBox second,
	                              double secondRadius, Vec3 travel) {
		if (firstRadius == 0) {
			Vec3 correction = push(second.center(), secondRadius, first, 0, travel.reverse());
			return correction == null ? null : correction.reverse();
		}
		return push(first.center(), firstRadius, second, secondRadius, travel);
	}

	private static @Nullable Vec3 push(Vec3 center, double radius, OrientedBox target, double otherRadius, Vec3 travel) {
		double reach = radius + otherRadius;
		Vec3 end = center.subtract(target.center());
		if (travel.lengthSqr() > reach * reach) {
			Vec3 sweep = crossing(end, travel, target, otherRadius, reach);
			if (sweep != null) return sweep;
		}

		Vec3 delta = otherRadius > 0 ? end : outside(end, target);
		double distance = delta.length();
		if (distance >= reach) return null;
		if (distance > EPSILON) return delta.scale(reach / distance - 1);
		if (otherRadius == 0) return escape(end, target, radius);

		return travel.lengthSqr() > EPSILON ? travel.normalize().scale(-reach) : new Vec3(reach, 0, 0);
	}

	private static @Nullable Vec3 crossing(Vec3 end, Vec3 travel, OrientedBox target, double otherRadius, double reach) {
		double remaining = 1;
		for (int i = 0; i < 10 && remaining > 0; i++) {
			Vec3 position = end.subtract(travel.scale(remaining));
			Vec3 delta = otherRadius > 0 ? position : outside(position, target);
			double distance = delta.length();
			if (distance < EPSILON || (i == 0 && distance < reach)) return null;

			Vec3 normal = delta.scale(1 / distance);
			double closing = -travel.dot(normal);
			if (closing <= EPSILON) return null;
			if (distance - reach < EPSILON) return normal.scale(remaining * closing + EPSILON);

			remaining -= (distance - reach) / closing;
		}
		return null;
	}

	private static Vec3 outside(Vec3 offset, OrientedBox box) {
		Vec3 half = box.halfExtents();
		return offset.subtract(project(offset, box.axisX(), half.x))
				.subtract(project(offset, box.axisY(), half.y))
				.subtract(project(offset, box.axisZ(), half.z));
	}

	private static Vec3 project(Vec3 offset, Vec3 axis, double half) {
		return axis.scale(Math.max(-half, Math.min(half, offset.dot(axis))));
	}

	private static Vec3 escape(Vec3 offset, OrientedBox box, double radius) {
		Vec3 half = box.halfExtents();
		double x = offset.dot(box.axisX());
		double y = offset.dot(box.axisY());
		double z = offset.dot(box.axisZ());
		double dx = half.x - Math.abs(x);
		double dy = half.y - Math.abs(y);
		double dz = half.z - Math.abs(z);
		if (dy <= dx && dy <= dz) return box.axisY().scale(Math.copySign(dy + radius, y));
		if (dx <= dz) return box.axisX().scale(Math.copySign(dx + radius, x));
		return box.axisZ().scale(Math.copySign(dz + radius, z));
	}
}
