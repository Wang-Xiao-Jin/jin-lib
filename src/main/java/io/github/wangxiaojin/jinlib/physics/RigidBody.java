package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.util.List;
import java.util.Objects;

/** 一次只属于一个 World。质量为 0 表示静态，角速度为世界轴弧度每秒。 */
public final class RigidBody {
	final double inverseMass;
	final Shape shape;
	final Object id;
	final int layer;
	int mask = -1;
	int query = -1;
	Vec3 position;
	Vec3 velocity = Vec3.ZERO;
	Vec3 spin = Vec3.ZERO;
	Quaterniond rotation = new Quaterniond();
	PhysicsMaterial material = PhysicsMaterial.DEFAULT;
	private Vec3 inverseInertia;
	private List<Shape.Core> parts;
	private Vec3 force = Vec3.ZERO;

	RigidBody(Object id, Shape shape, Vec3 position, double mass, int layer) {
		if (!(mass >= 0 && Double.isFinite(mass)) || Integer.bitCount(layer) != 1) {
			throw new IllegalArgumentException("Expected non-negative mass and one layer bit");
		}
		this.id = Objects.requireNonNull(id);
		this.shape = Objects.requireNonNull(shape);
		this.layer = layer;
		this.position = Shape.finite(position);
		inverseMass = mass == 0 ? 0 : 1 / mass;
		double value = inverseMass * 2.5 / (shape.radius * shape.radius);
		inverseInertia = new Vec3(value, value, value);
	}

	public Object id() {
		return id;
	}

	public Vec3 position() {
		return position;
	}

	public Vec3 velocity() {
		return velocity;
	}

	public Vec3 spin() {
		return spin;
	}

	public Quaterniond rotation() {
		return new Quaterniond(rotation);
	}

	public RigidBody pose(Vec3 center, Quaterniond orientation) {
		Quaterniond q = Shape.normalized(orientation);
		position = Shape.finite(center);
		rotation = q;
		parts = null;
		return this;
	}

	public RigidBody motion(Vec3 linear, Vec3 angular) {
		Shape.finite(angular);
		velocity = Shape.finite(linear);
		spin = angular;
		return this;
	}

	public RigidBody filters(int collisions, int queries) {
		mask = collisions;
		query = queries;
		return this;
	}

	public RigidBody material(PhysicsMaterial value) {
		material = Objects.requireNonNull(value);
		return this;
	}

	/** 绕局部三个主轴的转动惯量。默认按外接球估算。 */
	public RigidBody inertia(Vec3 diagonal) {
		Shape.positive(diagonal.x);
		Shape.positive(diagonal.y);
		Shape.positive(diagonal.z);
		if (inverseMass > 0) {
			inverseInertia = new Vec3(1 / diagonal.x, 1 / diagonal.y, 1 / diagonal.z);
		}
		return this;
	}

	public void addForce(Vec3 value) {
		force = force.add(Shape.finite(value));
	}

	public void impulse(Vec3 value, Vec3 point) {
		Shape.finite(point);
		velocity = velocity.add(Shape.finite(value).scale(inverseMass));
		spin = spin.add(angular(point.subtract(position).cross(value)));
	}

	Vec3 angular(Vec3 torque) {
		Vec3 local = Shape.rotate(rotation().conjugate(), torque);
		return Shape.rotate(rotation, local.multiply(inverseInertia));
	}

	Vec3 speed(Vec3 point) {
		return velocity.add(spin.cross(point.subtract(position)));
	}

	double weight(Vec3 point, Vec3 axis) {
		Vec3 lever = point.subtract(position).cross(axis);
		return inverseMass + lever.dot(angular(lever));
	}

	List<Shape.Core> parts() {
		if (parts == null) {
			parts = shape.at(position, rotation);
		}
		return parts;
	}

	void integrate(double dt, Vec3 gravity) {
		if (inverseMass == 0) return;
		velocity = velocity.add(gravity.add(force.scale(inverseMass)).scale(dt));
		spin = spin.scale(Math.pow(material.spinRetention(), dt * 20));
		pose(position.add(velocity.scale(dt)), rotation().integrate(dt, spin.x, spin.y, spin.z));
	}

	void clearForce() {
		force = Vec3.ZERO;
	}
}
