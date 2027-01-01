package demo;

import io.github.wangxiaojin.jinlib.physics.BodyMass;
import io.github.wangxiaojin.jinlib.physics.OrientedBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 宿主根据返回的接触时间和角速度增量更新实体。 */
public class Crate {
	/** 返回本步允许移动的比例。 */
	public static double travel(AABB body, AABB wall, Vec3 delta) {
		return Math.min(1, OrientedBox.fromAabb(body).sweep(OrientedBox.fromAabb(wall), delta));
	}

	/** 计算离心冲量产生的角速度增量。 */
	public static Vec3 spin(OrientedBox box, Vec3 hit, Vec3 impulse) {
		BodyMass mass = new BodyMass(box);
		return mass.angularResponse(box, hit.subtract(mass.center).cross(impulse));
	}
}
