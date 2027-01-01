package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** XPBD 距离网格。可用交叉边或四面体保持体积。 */
public final class SoftBody {
	private final Vec3[] points;
	private final Vec3[] velocity;
	private final boolean[] fixed;
	private final List<Edge> edges = new ArrayList<>();
	private final Shape particle;
	private double compliance = .0001;
	private double drag = .4;
	private double tear = Double.POSITIVE_INFINITY;
	private int mask = -1;

	public SoftBody(List<Vec3> vertices, double radius) {
		if (vertices.isEmpty()) throw new IllegalArgumentException("Empty mesh");
		points = vertices.stream().map(Shape::finite).toArray(Vec3[]::new);
		velocity = new Vec3[points.length];
		Arrays.fill(velocity, Vec3.ZERO);
		fixed = new boolean[points.length];
		particle = Shape.sphere(radius);
	}

	public SoftBody edge(int a, int b) {
		double distance = points[a].distanceTo(points[b]);
		Shape.positive(distance);
		edges.add(new Edge(a, b, distance));
		return this;
	}

	public SoftBody pin(int index, boolean value) {
		fixed[index] = value;
		velocity[index] = Vec3.ZERO;
		return this;
	}

	public SoftBody configure(double compliance, double drag, double tear, int mask) {
		if (!(compliance >= 0 && drag >= 0 && Double.isFinite(compliance + drag) && tear > 1)) {
			throw new IllegalArgumentException("Invalid mesh parameters");
		}
		this.compliance = compliance;
		this.drag = drag;
		this.tear = tear;
		this.mask = mask;
		return this;
	}

	public void impulse(int index, Vec3 delta) {
		if (!fixed[index]) {
			velocity[index] = velocity[index].add(Shape.finite(delta));
		}
	}

	public Vec3 point(int index) {
		return points[index];
	}

	public int edges() {
		return edges.size();
	}

	void step(double dt, Vec3 gravity, Iterable<RigidBody> bodies, int iterations) {
		Vec3[] start = points.clone();
		for (int i = 0; i < points.length; i++) {
			if (fixed[i]) continue;
			points[i] = points[i].add(velocity[i].add(gravity.scale(dt)).scale(dt));
		}
		edges.removeIf(e -> points[e.a].distanceTo(points[e.b]) > e.length * tear);
		double[] lambda = new double[edges.size()];
		double alpha = compliance / (dt * dt);
		for (int pass = 0; pass < iterations; pass++) {
			for (int i = 0; i < edges.size(); i++) {
				Edge e = edges.get(i);
				Vec3 difference = points[e.b].subtract(points[e.a]);
				double length = difference.length();
				int weights = (fixed[e.a] ? 0 : 1) + (fixed[e.b] ? 0 : 1);
				if (length < 1e-10 || weights == 0) continue;
				double change = (e.length - length - alpha * lambda[i]) / (weights + alpha);
				lambda[i] += change;
				Vec3 correction = difference.scale(change / length);
				if (!fixed[e.a]) {
					points[e.a] = points[e.a].subtract(correction);
				}
				if (!fixed[e.b]) {
					points[e.b] = points[e.b].add(correction);
				}
			}
			collide(bodies);
		}
		for (int i = 0; i < points.length; i++) {
			velocity[i] = points[i].subtract(start[i]).scale(Math.exp(-drag * dt) / dt);
		}
	}

	private void collide(Iterable<RigidBody> bodies) {
		for (RigidBody body : bodies) {
			if ((mask & body.layer) == 0) continue;
			for (int i = 0; i < points.length; i++) {
				if (fixed[i] || points[i].distanceTo(body.position) > body.shape.radius + particle.radius) continue;
				Collision.Contact c = Collision.closest(particle.at(points[i], new Quaterniond()), body.parts());
				if (c.gap() < 0) {
					points[i] = points[i].subtract(c.normal().scale(c.gap()));
				}
			}
		}
	}

	private record Edge(int a, int b, double length) {}
}
