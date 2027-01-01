package io.github.wangxiaojin.jinlib.physics;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;

/** 每维度一个服务端模拟器。步长单位为秒，调用方拥有实体同步和方块更新。 */
public final class World {
	private final Map<Object, RigidBody> bodies = new LinkedHashMap<>();
	private final Map<Long, Response> responses = new HashMap<>();
	private final List<Joint> joints = new ArrayList<>();
	private final Set<SoftBody> meshes = new LinkedHashSet<>();
	private final RigidBody ground = new RigidBody(this, Shape.sphere(1), Vec3.ZERO, 0, 1);
	private final Vec3 gravity;
	private final double dt;
	private final int iterations;
	private Map<Pair, Contact> active = new LinkedHashMap<>();
	private Consumer<Contact> listener = c -> {};
	private Consumer<World> before = w -> {};
	private Consumer<World> after = w -> {};
	private double remainder;
	private boolean stepping;

	public World(Vec3 gravity) {
		this(gravity, 1.0 / 100, 6);
	}

	public World(Vec3 gravity, double seconds, int iterations) {
		Shape.positive(seconds);
		if (iterations < 1 || iterations > 64) throw new IllegalArgumentException("Expected 1..64 iterations");
		this.gravity = Shape.finite(gravity);
		dt = seconds;
		this.iterations = iterations;
	}

	public RigidBody attach(Object id, Shape shape, Vec3 position, double mass, int layer) {
		RigidBody body = new RigidBody(id, shape, position, mass, layer);
		if (bodies.putIfAbsent(id, body) != null) throw new IllegalArgumentException("Duplicate body");
		return body;
	}

	public void remove(Object id) {
		RigidBody body = bodies.remove(id);
		if (body == null) return;
		joints.removeIf(j -> j.body == body || j.parent == body);
		active.keySet().removeIf(pair -> pair.a == body || pair.b == body);
	}

	public void addSoft(SoftBody mesh) {
		meshes.add(Objects.requireNonNull(mesh));
	}

	public void removeSoft(SoftBody mesh) {
		meshes.remove(mesh);
	}

	public Joint connect(RigidBody body, RigidBody parent, Vec3 hit, Vec3 anchor, Vec3 axis, Joint.Mode mode) {
		if (body == parent || bodies.get(body.id) != body || (parent != ground && bodies.get(parent.id) != parent)) {
			throw new IllegalArgumentException("Expected two different bodies from this world");
		}
		Joint joint = new Joint(body, parent, hit, anchor, axis, mode);
		joints.add(joint);
		return joint;
	}

	public Joint attachToBlock(RigidBody body, Vec3 hit, Vec3 anchor, Vec3 axis, Joint.Mode mode) {
		return connect(body, ground, hit, anchor, axis, mode);
	}

	public void detach(Joint joint) {
		joints.remove(joint);
	}

	public void pair(int a, int b, Response response) {
		if (Integer.bitCount(a) != 1 || Integer.bitCount(b) != 1) throw new IllegalArgumentException("Invalid layers");
		if (a == b && response.reverse() != response) throw new IllegalArgumentException("Ambiguous one-way pair");
		responses.put(key(a, b), Objects.requireNonNull(response));
		responses.put(key(b, a), response.reverse());
	}

	private static long key(int a, int b) {
		return (long) a << 32 | Integer.toUnsignedLong(b);
	}

	public void onContact(Consumer<Contact> value) {
		listener = Objects.requireNonNull(value);
	}

	public void hooks(Consumer<World> pre, Consumer<World> post) {
		before = Objects.requireNonNull(pre);
		after = Objects.requireNonNull(post);
	}

	/** 最多追赶 32 步，其余时间保留，传 0 可继续追赶。 */
	public int advance(double seconds) {
		if (stepping || !(seconds >= 0 && Double.isFinite(seconds + remainder))) {
			throw new IllegalArgumentException("Invalid or recursive step");
		}
		remainder += seconds;
		int count = 0;
		stepping = true;
		try {
			while (remainder >= dt * (1 - 1e-10) && count < 32) {
				remainder = Math.max(0, remainder - dt);
				before.accept(this);
				simulate();
				after.accept(this);
				count++;
			}
			return count;
		} finally {
			stepping = false;
		}
	}

	private void simulate() {
		Map<RigidBody, Collision.Motion> starts = new LinkedHashMap<>();
		for (RigidBody body : bodies.values()) {
			Vec3 start = body.position;
			Quaterniond q = body.rotation();
			body.integrate(dt, gravity);
			body.clearForce();
			starts.put(body, new Collision.Motion(body.shape, start, q, body.position.subtract(start),
					body.inverseMass == 0 ? Vec3.ZERO : body.spin.scale(dt)));
		}
		Map<Pair, Contact> current = new LinkedHashMap<>();
		List<RigidBody> list = new ArrayList<>(bodies.values());
		for (int i = 0; i < list.size(); i++) {
			for (int k = i + 1; k < list.size(); k++) {
				RigidBody a = list.get(i);
				RigidBody b = list.get(k);
				detect(a, b, starts.get(a), starts.get(b), current);
			}
		}
		for (int i = 0; i < iterations; i++) {
			for (Map.Entry<Pair, Contact> entry : current.entrySet()) {
				Contact contact = entry.getValue();
				if (contact.response != Response.TRIGGER) {
					entry.getKey().resolve(contact.hit, i == 0, contact.response);
				}
			}
			for (Joint joint : joints) {
				joint.solve(dt, i == 0);
			}
		}
		joints.removeIf(Joint::broken);
		for (SoftBody mesh : meshes) {
			mesh.step(dt, gravity, list, iterations);
		}
		List<Contact> events = new ArrayList<>(current.values());
		active.forEach((pair, old) -> {
			if (!current.containsKey(pair)) {
				events.add(new Contact(pair.a, pair.b, old.hit, old.response, Phase.END));
			}
		});
		active = current;
		events.forEach(listener);
	}

	private void detect(RigidBody a, RigidBody b, Collision.Motion ma, Collision.Motion mb, Map<Pair, Contact> current) {
		if ((a.mask & b.layer) == 0 || (b.mask & a.layer) == 0) return;
		Response response = responses.getOrDefault(key(a.layer, b.layer), Response.SOLID);
		if (response == Response.IGNORE || a.inverseMass + b.inverseMass == 0) return;
		double travel = ma.travel().subtract(mb.travel()).length();
		double reach = a.shape.radius + b.shape.radius;
		if (a.position.distanceTo(b.position) > reach + travel + Collision.EPS) return;
		Pair pair = new Pair(a, b);
		Collision.Contact hit = Collision.closest(a.parts(), b.parts());
		if (!active.containsKey(pair) && (travel > Collision.EPS || ma.turn().lengthSqr() + mb.turn().lengthSqr() > 1e-12)) {
			Optional<Collision.Hit> sweep = Collision.sweep(ma, mb);
			if (sweep.isPresent() && sweep.get().fraction() > 0) {
				Collision.Hit contact = sweep.get();
				if (response.first) {
					rewind(a, ma, contact.fraction());
				}
				if (response.second) {
					rewind(b, mb, contact.fraction());
				}
				hit = new Collision.Contact(contact.normal(), contact.point(), 0);
			}
		}
		if (hit.gap() > Collision.EPS) return;
		Phase phase = active.containsKey(pair) ? Phase.STAY : Phase.BEGIN;
		current.put(pair, new Contact(a, b, hit, response, phase));
	}

	private static void rewind(RigidBody body, Collision.Motion motion, double t) {
		if (body.inverseMass == 0) return;
		Vec3 turn = motion.turn();
		body.pose(motion.position().add(motion.travel().scale(t)), motion.rotation().integrate(t, turn.x, turn.y, turn.z));
	}

	public Optional<Pick> raycast(Vec3 origin, Vec3 direction, double reach, int mask) {
		Shape.positive(reach);
		Vec3 travel = Shape.unit(direction).scale(reach);
		Pick nearest = null;
		for (RigidBody body : bodies.values()) {
			if ((body.query & mask) == 0) continue;
			var hit = Collision.ray(origin, travel, body.shape, body.position, body.rotation);
			if (hit.isPresent() && (nearest == null || hit.get().fraction() < nearest.hit.fraction())) {
				nearest = new Pick(body, hit.get());
			}
		}
		return Optional.ofNullable(nearest);
	}

	/** 保持命中点切向坐标，将最靠近支撑面的特征贴面。返回空表示被其他碰撞体阻挡。 */
	public Optional<Vec3> fitFace(Shape shape, Quaterniond rotation, Vec3 point, Vec3 normal, int layers) {
		Vec3 n = Shape.unit(normal);
		Quaterniond q = Shape.normalized(rotation);
		double offset = shape.at(Vec3.ZERO, q).stream().mapToDouble(p -> p.max(n.scale(-1))).max().orElseThrow();
		Vec3 center = Shape.finite(point).add(n.scale(offset));
		var parts = shape.at(center, q);
		for (RigidBody body : bodies.values()) {
			if ((body.layer & layers) == 0 || center.distanceTo(body.position) > shape.radius + body.shape.radius) continue;
			if (Collision.closest(parts, body.parts()).gap() < -Collision.EPS) return Optional.empty();
		}
		return Optional.of(center);
	}

	public enum Response {
		SOLID(true, true), TRIGGER(false, false), IGNORE(false, false), FIRST_ONLY(true, false), SECOND_ONLY(false, true);

		private final boolean first;
		private final boolean second;

		Response(boolean first, boolean second) {
			this.first = first;
			this.second = second;
		}

		private Response reverse() {
			if (this == FIRST_ONLY) return SECOND_ONLY;
			if (this == SECOND_ONLY) return FIRST_ONLY;
			return this;
		}
	}

	public enum Phase { BEGIN, STAY, END }
	public record Contact(RigidBody first, RigidBody second, Collision.Contact hit, Response response, Phase phase) {}
	public record Pick(RigidBody body, Collision.Hit hit) {}

	private record Pair(RigidBody a, RigidBody b) {
		private void resolve(Collision.Contact hit, boolean first, Response response) {
			double massA = response.first ? a.inverseMass : 0;
			double massB = response.second ? b.inverseMass : 0;
			if (massA + massB == 0) return;

			Vec3 n = hit.normal();
			Vec3 p = hit.point();
			if (first && hit.gap() < 0) {
				Vec3 correction = n.scale(-hit.gap() / (massA + massB));
				if (massA > 0) {
					a.pose(a.position.add(correction.scale(massA)), a.rotation);
				}
				if (massB > 0) {
					b.pose(b.position.subtract(correction.scale(massB)), b.rotation);
				}
			}
			Vec3 relative = a.speed(p).subtract(b.speed(p));
			double speed = relative.dot(n);
			if (speed >= 0) return;
			double bounce = first && speed < -.5 ? Math.min(a.material.restitution(), b.material.restitution()) : 0;
			double impulse = -(1 + bounce) * speed / weight(p, n, response);
			apply(p, n.scale(impulse), response);
			Vec3 tangent = relative.subtract(n.scale(speed));
			if (tangent.lengthSqr() < 1e-16) return;
			Vec3 t = Shape.unit(tangent);
			double force = tangent.length() / weight(p, t, response);
			double grip = Math.sqrt(a.material.staticFriction() * b.material.staticFriction());
			if (force > grip * impulse) {
				force = Math.sqrt(a.material.dynamicFriction() * b.material.dynamicFriction()) * impulse;
			}
			apply(p, t.scale(-force), response);
		}

		private double weight(Vec3 point, Vec3 axis, Response response) {
			return (response.first ? a.weight(point, axis) : 0) + (response.second ? b.weight(point, axis) : 0);
		}

		private void apply(Vec3 p, Vec3 impulse, Response response) {
			if (response.first) {
				a.impulse(impulse, p);
			}
			if (response.second) {
				b.impulse(impulse.scale(-1), p);
			}
		}
	}
}
