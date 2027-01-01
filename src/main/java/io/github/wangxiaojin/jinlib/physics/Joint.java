package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

/** 连接两个刚体或固定世界锚点。角度用弧度，长度用格。 */
public final class Joint {
	final RigidBody body;
	final RigidBody parent;
	final Mode mode;
	private final Vec3 local;
	private final Vec3 anchor;
	private final Vec3 axis;
	private final Quaterniond relative;
	private double low = Double.NEGATIVE_INFINITY;
	private double high = Double.POSITIVE_INFINITY;
	private double speed;
	private double torque;
	private double length;
	private double stiffness = 40;
	private double damping = 4;
	private double breakForce = Double.POSITIVE_INFINITY;
	private double breakTorque = Double.POSITIVE_INFINITY;
	private boolean enabled = true;
	private boolean broken;

	Joint(RigidBody body, RigidBody parent, Vec3 hit, Vec3 base, Vec3 axis, Mode mode) {
		this.body = body;
		this.parent = parent;
		this.mode = java.util.Objects.requireNonNull(mode);
		Quaterniond inverse = parent.rotation().conjugate();
		this.axis = Shape.rotate(inverse, Shape.unit(axis));
		local = Shape.rotate(body.rotation().conjugate(), Shape.finite(hit).subtract(body.position));
		anchor = Shape.rotate(inverse, Shape.finite(base).subtract(parent.position));
		relative = inverse.mul(body.rotation);
		length = hit.distanceTo(base);
	}

	public Joint limits(double min, double max) {
		if ((mode != Mode.HINGE && mode != Mode.SLIDER) || !(min < max)) throw new IllegalArgumentException();
		low = min;
		high = max;
		return this;
	}

	public Joint motor(double target, double maximum) {
		if (mode != Mode.HINGE || !Double.isFinite(target + maximum) || maximum < 0) throw new IllegalArgumentException();
		speed = target;
		torque = maximum;
		return this;
	}

	public Joint length(double rest) {
		if ((mode != Mode.ROPE && mode != Mode.SPRING) || !(rest >= 0 && Double.isFinite(rest))) {
			throw new IllegalArgumentException();
		}
		length = rest;
		return this;
	}

	public Joint spring(double k, double drag) {
		if (mode != Mode.SPRING || !(k >= 0 && drag >= 0 && Double.isFinite(k + drag))) throw new IllegalArgumentException();
		stiffness = k;
		damping = drag;
		return this;
	}

	public Joint breaking(double force, double moment) {
		if (!(force >= 0 && moment >= 0)) throw new IllegalArgumentException();
		breakForce = force;
		breakTorque = moment;
		return this;
	}

	public void enabled(boolean value) {
		enabled = value;
	}

	public boolean broken() {
		return broken;
	}

	void solve(double dt, boolean first) {
		if (broken || !enabled) return;
		Vec3 p = body.position.add(Shape.rotate(body.rotation, local));
		Vec3 q = parent.position.add(Shape.rotate(parent.rotation, anchor));
		Vec3 delta = p.subtract(q);
		if (mode == Mode.SPRING || mode == Mode.ROPE) {
			if (delta.lengthSqr() < 1e-18 || mode == Mode.SPRING && !first) return;
			Vec3 n = Shape.unit(delta);
			double error = delta.length() - length;
			double v = body.speed(p).subtract(parent.speed(q)).dot(n);
			if (mode == Mode.SPRING) {
				apply(p, q, n.scale(-(error * stiffness + v * damping) * dt), dt);
				return;
			}
			if (error >= 0) {
				double w = body.weight(p, n) + parent.weight(q, n);
				if (w > 0) {
					apply(p, q, n.scale(Math.min(0, -v - .25 * error / dt) / w), dt);
				}
			}
			return;
		}
		Vec3 n = Shape.rotate(parent.rotation, axis);
		Vec3 one = Shape.unit(n.cross(Math.abs(n.x) < .8 ? Shape.X : Shape.Y));
		Vec3 two = n.cross(one);
		linear(p, q, one, delta.dot(one), dt);
		linear(p, q, two, delta.dot(two), dt);
		double offset = delta.dot(n);
		if (mode != Mode.SLIDER || offset < low || offset > high) {
			linear(p, q, n, mode == Mode.SLIDER ? outside(offset) : offset, dt);
		}
		if (mode != Mode.BALL && !broken) {
			orient(n, one, two, dt, first);
		}
	}

	private double outside(double value) {
		return value - Math.min(high, Math.max(low, value));
	}

	private void linear(Vec3 p, Vec3 q, Vec3 n, double delta, double dt) {
		double w = body.weight(p, n) + parent.weight(q, n);
		if (w <= 0 || broken) return;
		double v = body.speed(p).subtract(parent.speed(q)).dot(n);
		apply(p, q, n.scale((-v - .25 * delta / dt) / w), dt);
	}

	private void apply(Vec3 p, Vec3 q, Vec3 impulse, double dt) {
		if (impulse.length() > breakForce * dt) {
			broken = true;
			return;
		}
		body.impulse(impulse, p);
		parent.impulse(impulse.scale(-1), q);
	}

	private void orient(Vec3 n, Vec3 one, Vec3 two, double dt, boolean first) {
		Quaterniond error = body.rotation().mul(parent.rotation().mul(relative).conjugate());
		Vec3 imaginary = new Vec3(error.x, error.y, error.z).scale(error.w < 0 ? -1 : 1);
		Vec3 correction = imaginary.scale(-.5 / dt);
		angular(one, correction.dot(one), Double.POSITIVE_INFINITY, dt);
		angular(two, correction.dot(two), Double.POSITIVE_INFINITY, dt);
		if (mode != Mode.HINGE) {
			angular(n, correction.dot(n), Double.POSITIVE_INFINITY, dt);
			return;
		}
		double angle = 2 * Math.atan2(imaginary.dot(n), Math.abs(error.w));
		if (angle < low || angle > high) {
			angular(n, -.25 * outside(angle) / dt, Double.POSITIVE_INFINITY, dt);
			return;
		}
		if (first && torque > 0) {
			angular(n, speed, torque * dt, dt);
		}
	}

	private void angular(Vec3 n, double target, double limit, double dt) {
		double w = n.dot(body.angular(n).add(parent.angular(n)));
		if (w <= 0 || broken) return;
		double amount = (target - body.spin.subtract(parent.spin).dot(n)) / w;
		amount = Math.min(limit, Math.max(-limit, amount));
		if (Math.abs(amount) > breakTorque * dt) {
			broken = true;
			return;
		}
		body.spin = body.spin.add(body.angular(n.scale(amount)));
		parent.spin = parent.spin.subtract(parent.angular(n.scale(amount)));
	}

	public enum Mode { FIXED, ROPE, HINGE, SLIDER, BALL, SPRING }
}
