package io.github.wangxiaojin.jinlib.physics;

import io.github.wangxiaojin.jinlib.physics.Shape.Core;
import io.github.wangxiaojin.jinlib.physics.Shape.Edge;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** 凸核投影与圆角特征查询。法线由第二个物体指向第一个物体。 */
public final class Collision {
	static final double EPS = 1e-7;

	private Collision() {}

	/** 两个形状需处于同一坐标系，负间距表示重叠。 */
	public static Contact closest(Shape first, Shape second) {
		return closest(first.parts, second.parts);
	}

	static Contact closest(List<Core> a, List<Core> b) {
		Contact best = null;
		for (Core left : a) {
			for (Core right : b) {
				Contact candidate = test(left, right);
				if (best == null || candidate.gap < best.gap) {
					best = candidate;
				}
			}
		}
		return best;
	}

	private static Contact test(Core a, Core b) {
		Projection sat = new Projection(a, b);
		for (Vec3 n : Shape.BASIS) {
			sat.axis(n);
		}
		for (Vec3 n : a.faces()) {
			sat.axis(n);
		}
		for (Vec3 n : b.faces()) {
			sat.axis(n);
		}
		List<Vec3> other = directions(b);
		for (Vec3 u : directions(a)) {
			for (Vec3 v : other) {
				sat.axis(u.cross(v));
			}
		}
		if (a.rounding() + b.rounding() > 0) {
			for (Vec3 p : a.points()) {
				for (Vec3 q : b.points()) {
					sat.axis(p.subtract(q));
				}
			}
			sat.pointEdges(a, b);
			sat.pointEdges(b, a);
		}
		Vec3 normal = sat.normal;
		Vec3 pa = a.support(normal.scale(-1));
		Vec3 pb = b.support(normal);
		Vec3 point = pa.add(pb).scale(.5);
		if (a.rounding() == 0 && b.rounding() == 0) {
			Vec3 tangent = Shape.unit(normal.cross(Math.abs(normal.x) < .8 ? Shape.X : Shape.Y));
			point = centerOverlap(a, b, point, tangent);
			point = centerOverlap(a, b, point, normal.cross(tangent));
		}
		if (a.rounding() > 0 && b.rounding() == 0) {
			point = pa;
		}
		if (b.rounding() > 0 && a.rounding() == 0) {
			point = pb;
		}
		return new Contact(normal, point, sat.gap);
	}

	private static Vec3 centerOverlap(Core a, Core b, Vec3 point, Vec3 tangent) {
		double high = Math.min(a.max(tangent), b.max(tangent));
		Vec3 back = tangent.scale(-1);
		double low = -Math.min(a.max(back), b.max(back));
		return point.add(tangent.scale((low + high) * .5 - point.dot(tangent)));
	}

	private static List<Vec3> directions(Core core) {
		List<Vec3> directions = new ArrayList<>();
		for (Edge e : core.edges()) {
			Shape.addAxis(directions, Shape.unit(core.points().get(e.b()).subtract(core.points().get(e.a()))));
		}
		return directions;
	}

	/** 两个形状各自沿世界坐标平移并绕局部原点转动，转角向量使用弧度。 */
	public static Optional<Hit> sweep(Motion a, Motion b) {
		Hit best = null;
		for (Core first : a.shape.parts) {
			for (Core second : b.shape.parts) {
				Hit hit = advance(first, a, second, b);
				if (hit != null && (best == null || hit.fraction < best.fraction)) {
					best = hit;
				}
			}
		}
		return Optional.ofNullable(best);
	}

	static Optional<Hit> ray(Vec3 origin, Vec3 travel, Shape shape, Vec3 position, Quaterniond rotation) {
		Core point = new Core(List.of(Vec3.ZERO), List.of(), List.of(), 0);
		Motion ray = new Motion(shape, origin, new Quaterniond(), travel, Vec3.ZERO);
		Motion target = new Motion(shape, position, rotation, Vec3.ZERO, Vec3.ZERO);
		Hit best = null;
		for (Core part : shape.parts) {
			Hit hit = advance(point, ray, part, target);
			if (hit != null && (best == null || hit.fraction < best.fraction)) {
				best = new Hit(hit.fraction, origin.add(travel.scale(hit.fraction)), hit.normal);
			}
		}
		return Optional.ofNullable(best);
	}

	private static Hit advance(Core left, Motion a, Core right, Motion b) {
		double turn = left.radius() * a.turn.length() + right.radius() * b.turn.length();
		Vec3 relative = b.travel.subtract(a.travel);
		double fraction = 0;
		for (int i = 0; i < 192 && fraction <= 1 + EPS; i++) {
			double t = Math.min(1, fraction);
			Contact c = test(a.at(left, t), b.at(right, t));
			if (c.gap <= EPS) return new Hit(t, c.point, c.normal);
			double closing = relative.dot(c.normal) + turn;
			if (closing <= 0) return null;
			fraction += c.gap / closing;
		}
		return null;
	}

	public record Contact(Vec3 normal, Vec3 point, double gap) {}

	public record Hit(double fraction, Vec3 point, Vec3 normal) {}

	public record Motion(Shape shape, Vec3 position, Quaterniond rotation, Vec3 travel, Vec3 turn) {
		public Motion {
			rotation = Shape.normalized(rotation);
			Shape.finite(position);
			Shape.finite(travel);
			Shape.finite(turn);
		}

		@Override
		public Quaterniond rotation() {
			return new Quaterniond(rotation);
		}

		private Core at(Core core, double t) {
			Quaterniond q = new Quaterniond(rotation).integrate(t, turn.x, turn.y, turn.z);
			return core.at(position.add(travel.scale(t)), q);
		}
	}

	private static final class Projection {
		private final Core a;
		private final Core b;
		private double gap = Double.NEGATIVE_INFINITY;
		private Vec3 normal = Shape.Y;

		private Projection(Core a, Core b) {
			this.a = a;
			this.b = b;
		}

		private void axis(Vec3 direction) {
			if (direction.lengthSqr() < 1e-20) return;
			Vec3 n = Shape.unit(direction);
			Vec3 back = n.scale(-1);
			consider(n, -a.max(back) - b.max(n));
			consider(back, -a.max(n) - b.max(back));
		}

		private void consider(Vec3 n, double distance) {
			if (distance <= gap) return;
			gap = distance;
			normal = n;
		}

		private void pointEdges(Core points, Core edges) {
			for (Edge e : edges.edges()) {
				Vec3 start = edges.points().get(e.a());
				Vec3 segment = edges.points().get(e.b()).subtract(start);
				for (Vec3 p : points.points()) {
					Vec3 delta = p.subtract(start);
					double t = delta.dot(segment) / segment.lengthSqr();
					if (t > 0 && t < 1) {
						axis(delta.subtract(segment.scale(t)));
					}
				}
			}
		}
	}
}
