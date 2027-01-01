package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** 不可变的局部凸体或复合体。尺寸用格，球与胶囊用解析圆角。 */
public final class Shape {
	static final Vec3 X = new Vec3(1, 0, 0);
	static final Vec3 Y = new Vec3(0, 1, 0);
	static final Vec3 Z = new Vec3(0, 0, 1);
	static final List<Vec3> BASIS = List.of(X, Y, Z);
	final List<Core> parts;
	final double radius;

	private Shape(List<Core> parts) {
		if (parts.isEmpty()) throw new IllegalArgumentException("Empty shape");
		this.parts = List.copyOf(parts);
		radius = parts.stream().mapToDouble(Core::radius).max().orElseThrow();
	}

	/** 三轴均为全长。 */
	public static Shape box(double x, double y, double z) {
		positive(x);
		positive(y);
		positive(z);
		List<Vec3> points = new ArrayList<>();
		List<Edge> edges = new ArrayList<>();
		for (int i = 0; i < 8; i++) {
			points.add(new Vec3((i & 1) == 0 ? -x / 2 : x / 2, (i & 2) == 0 ? -y / 2 : y / 2,
					(i & 4) == 0 ? -z / 2 : z / 2));
			for (int bit : new int[]{1, 2, 4}) {
				if ((i & bit) == 0) {
					edges.add(new Edge(i, i | bit));
				}
			}
		}
		return new Shape(List.of(new Core(points, BASIS, edges, 0)));
	}

	public static Shape sphere(double radius) {
		positive(radius);
		return new Shape(List.of(new Core(List.of(Vec3.ZERO), List.of(), List.of(), radius)));
	}

	/** length 为局部 Y 轴上两个球心的间距，不含两端的半球。 */
	public static Shape capsule(double radius, double length) {
		positive(radius);
		positive(length);
		return new Shape(List.of(new Core(List.of(Y.scale(-length / 2), Y.scale(length / 2)),
				List.of(), List.of(new Edge(0, 1)), radius)));
	}

	/** 小型三维点集的凸包。共面的三角形归为一个支撑平面。 */
	public static Shape convex(List<Vec3> vertices) {
		List<Vec3> points = vertices.stream().map(Shape::finite).distinct().toList();
		int count = points.size();
		if (count < 4 || count > 64) throw new IllegalArgumentException("Expected 4..64 distinct vertices");
		List<Vec3> faces = new ArrayList<>();
		List<Edge> edges = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			for (int j = i + 1; j < count; j++) {
				Vec3 a = points.get(i);
				Vec3 edge = points.get(j).subtract(a);
				List<Vec3> adjacent = new ArrayList<>();
				for (Vec3 p : points) {
					Vec3 normal = edge.cross(p.subtract(a));
					if (normal.lengthSqr() < 1e-18) continue;
					normal = unit(normal);
					if (supports(points, a, normal)) {
						addAxis(adjacent, normal);
					}
				}
				if (adjacent.size() < 2) continue;
				edges.add(new Edge(i, j));
				for (Vec3 normal : adjacent) {
					addAxis(faces, normal);
				}
			}
		}
		if (faces.size() < 3) throw new IllegalArgumentException("Degenerate hull");
		return new Shape(List.of(new Core(points, faces, edges, 0)));
	}

	private static boolean supports(List<Vec3> points, Vec3 a, Vec3 normal) {
		boolean above = false;
		boolean below = false;
		for (Vec3 point : points) {
			double dot = point.subtract(a).dot(normal);
			above |= dot > 1e-9;
			below |= dot < -1e-9;
			if (above && below) return false;
		}
		return above || below;
	}

	static void addAxis(List<Vec3> axes, Vec3 axis) {
		for (Vec3 other : axes) {
			if (Math.abs(other.dot(axis)) > 1 - 1e-10) return;
		}
		axes.add(axis);
	}

	public static Shape compound(Shape... shapes) {
		return new Shape(Arrays.stream(shapes).flatMap(part -> part.parts.stream()).toList());
	}

	public Shape transformed(Vec3 origin, Quaterniond rotation) {
		return new Shape(at(finite(origin), normalized(rotation)));
	}

	List<Core> at(Vec3 origin, Quaterniond rotation) {
		return parts.stream().map(part -> part.at(origin, rotation)).toList();
	}

	static Vec3 rotate(Quaterniond q, Vec3 v) {
		Vector3d result = q.transform(new Vector3d(v.x, v.y, v.z));
		return new Vec3(result.x, result.y, result.z);
	}

	static Vec3 unit(Vec3 v) {
		positive(v.length());
		return v.scale(1 / v.length());
	}

	static void positive(double value) {
		if (!(value > 0 && Double.isFinite(value))) throw new IllegalArgumentException("Expected positive finite value");
	}

	static Vec3 finite(Vec3 v) {
		if (!Double.isFinite(v.lengthSqr())) throw new IllegalArgumentException("Invalid vector");
		return v;
	}

	static Quaterniond normalized(Quaterniond rotation) {
		positive(rotation.lengthSquared());
		return new Quaterniond(rotation).normalize();
	}

	record Edge(int a, int b) {}

	record Core(List<Vec3> points, List<Vec3> faces, List<Edge> edges, double rounding) {
		Core {
			points = List.copyOf(points);
			faces = List.copyOf(faces);
			edges = List.copyOf(edges);
		}

		Core at(Vec3 origin, Quaterniond rotation) {
			return new Core(points.stream().map(p -> rotate(rotation, p).add(origin)).toList(),
					faces.stream().map(n -> rotate(rotation, n)).toList(), edges, rounding);
		}

		double radius() {
			return points.stream().mapToDouble(Vec3::length).max().orElseThrow() + rounding;
		}

		double max(Vec3 n) {
			double result = Double.NEGATIVE_INFINITY;
			for (Vec3 point : points) {
				result = Math.max(result, point.dot(n));
			}
			return result + rounding;
		}

		Vec3 support(Vec3 n) {
			double plane = max(n) - rounding;
			Vec3 sum = Vec3.ZERO;
			int count = 0;
			for (Vec3 p : points) {
				if (plane - p.dot(n) > 1e-7) continue;
				sum = sum.add(p);
				count++;
			}
			return sum.scale(1.0 / count).add(n.scale(rounding));
		}
	}
}
