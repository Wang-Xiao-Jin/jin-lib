package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** 分节体只以一个实体参与调度，接触点和冲量归属命中的节。 */
public interface ISegmentedBody extends IPhysicsBody {
	int size();

	OrientedBox sectionBox(int index, float partial);

	boolean sectionMayIntersect(int index, AABB swept);

	Vec3 sectionTravel(int index);

	Vec3 sectionVelocity(int index);

	double inverseMass(int index);

	void applyContact(int index, Vec3 correction, Vec3 impulse);

	void finishContacts();

	boolean isPhysicsSleeping();

	void wakePhysics();
}
