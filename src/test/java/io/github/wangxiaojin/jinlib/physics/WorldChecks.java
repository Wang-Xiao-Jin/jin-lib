package io.github.wangxiaojin.jinlib.physics;

import demo.Playground;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.util.ArrayList;
import java.util.List;

/** 三个平台在同一批输入上验证动力学和几何边界。 */
public final class WorldChecks {
	private static final Vec3 ZERO = Vec3.ZERO;
	private static final Shape BALL = Shape.sphere(.5);

	private WorldChecks() {}

	public static void run() {
		Playground demo = new Playground();
		check(demo.tick().y < 3);
		check(demo.placement(new Vec3(2, 5, 1), Shape.Y.scale(-1)).isPresent());
		geometry();
		simulate();
		filters();
		joints();
		mesh();
		System.out.println("Verified shapes, sweeps, world, triggers, picking, placement, six joints and XPBD");
	}

	private static void geometry() {
		Shape cube = Shape.box(2, 2, 2);
		Shape corner = BALL.transformed(new Vec3(1.4, 1.4, 0), new Quaterniond());
		check(Collision.closest(cube, corner).gap() > .06);
		Shape capsule = Shape.capsule(.25, 2).transformed(new Vec3(0, 2, 0), new Quaterniond());
		near(Collision.closest(capsule, cube).gap(), -.25);
		Shape hull = Shape.convex(List.of(ZERO, Shape.X, Shape.Y, Shape.Z));
		check(Collision.closest(hull, BALL.transformed(new Vec3(.8, .8, .8), new Quaterniond())).gap() > 0);
		check(Collision.closest(hull, BALL).gap() < 0);
		Shape rod = Shape.box(4, .1, .1);
		var a = new Collision.Motion(rod, ZERO, new Quaterniond(), ZERO, Shape.Z.scale(Math.PI));
		var b = new Collision.Motion(Shape.sphere(.1), Shape.Y.scale(1.7), new Quaterniond(), ZERO, ZERO);
		double time = Collision.sweep(a, b).orElseThrow().fraction();
		check(time > .4 && time < .5);
		near(time, Collision.sweep(b, a).orElseThrow().fraction());
		var c = new Collision.Motion(BALL, ZERO, new Quaterniond(), Shape.X.scale(3), ZERO);
		var d = new Collision.Motion(BALL, Shape.X.scale(5), new Quaterniond(), Shape.X.scale(-2), ZERO);
		near(Collision.sweep(c, d).orElseThrow().fraction(), .8);
	}

	private static void simulate() {
		World world = new World(Shape.Y.scale(-20));
		int[] calls = new int[2];
		world.hooks(w -> calls[0]++, w -> calls[1]++);
		world.attach("floor", Shape.box(20, 1, 20), Shape.Y.scale(-.5), 0, 1);
		RigidBody ball = world.attach("ball", BALL, Shape.Y.scale(4), 1, 2);
		for (int i = 0; i < 40; i++) {
			check(world.advance(.05) == 5);
		}
		near(ball.position().y, .5);
		check(calls[0] == 200 && calls[1] == 200);
		check(world.fitFace(BALL, new Quaterniond(), ZERO, Shape.Y, -1).isEmpty());
		near(world.fitFace(BALL, new Quaterniond(), ZERO, Shape.Y, 1).orElseThrow().y, .5);
		check(world.raycast(Shape.Y.scale(5), Shape.Y.scale(-1), 8, -1).orElseThrow().body() == ball);
		ball.filters(-1, 2);
		near(world.raycast(Shape.Y.scale(5), Shape.Y.scale(-1), 8, 1).orElseThrow().hit().point().y, 0);
		world.remove("ball");
		RigidBody fast = world.attach("fast", BALL, Shape.Y.scale(4), 1, 2);
		fast.motion(Shape.Y.scale(-1000), ZERO);
		world.advance(.01);
		check(fast.position().y >= .499 && fast.velocity().y >= 0);
		world.remove("fast");
		RigidBody box = world.attach("offset", Shape.box(1, 1, 1), new Vec3(6, 2, 0), 1, 2);
		for (int i = 0; i < 30; i++) {
			world.advance(.05);
		}
		near(box.position().y, .5);
		near(box.spin().length(), 0);
		world.remove("offset");
		Shape pair = Shape.compound(BALL.transformed(Shape.X, new Quaterniond()),
				BALL.transformed(Shape.X.scale(-1), new Quaterniond()));
		world.attach("pair", pair, Shape.Y.scale(2), 1, 4).filters(0, 4);
		check(world.raycast(new Vec3(0, 2, 3), Shape.Z.scale(-1), 6, 4).isEmpty());
		near(world.raycast(new Vec3(1, 2, 3), Shape.Z.scale(-1), 6, 4).orElseThrow().hit().point().z, .5);
	}

	private static void filters() {
		World world = new World(ZERO);
		List<World.Phase> events = new ArrayList<>();
		world.onContact(c -> events.add(c.phase()));
		world.attach("a", BALL, ZERO, 1, 1);
		RigidBody b = world.attach("b", BALL, ZERO, 1, 2);
		world.pair(2, 1, World.Response.TRIGGER);
		world.advance(.02);
		near(b.position().length(), 0);
		b.filters(0, 0);
		world.advance(.01);
		b.filters(-1, -1);
		world.pair(1, 2, World.Response.IGNORE);
		world.advance(.01);
		check(events.equals(List.of(World.Phase.BEGIN, World.Phase.STAY, World.Phase.END)));
		world.pair(2, 1, World.Response.FIRST_ONLY);
		world.advance(.01);
		near(b.position().length(), 1);
		world.pair(1, 2, World.Response.SECOND_ONLY);
		b.pose(ZERO, new Quaterniond());
		world.advance(.01);
		near(b.position().length(), 1);
	}

	private static void joints() {
		for (Joint.Mode mode : Joint.Mode.values()) {
			World world = new World(ZERO);
			RigidBody body = world.attach("toy", BALL, Shape.X, 1, 1);
			Joint joint = world.attachToBlock(body, Shape.X, ZERO, Shape.X, mode);
			if (mode == Joint.Mode.HINGE) {
				joint.motor(3, 5).limits(-.3, .3);
			}
			if (mode == Joint.Mode.SLIDER) {
				joint.limits(-.25, .25);
			}
			if (mode == Joint.Mode.ROPE) {
				joint.length(.7);
			}
			if (mode == Joint.Mode.SPRING) {
				joint.length(.5).spring(40, 8);
			}
			body.motion(mode == Joint.Mode.SPRING ? Shape.X : new Vec3(.1, 1, 0), Shape.Y);
			for (int i = 0; i < 20; i++) {
				world.advance(.05);
			}
			switch (mode) {
				case BALL -> check(body.position().length() < .001 && body.spin().length() > .1);
				case FIXED -> check(body.position().length() < .001 && body.spin().length() < .001);
				case HINGE -> check(Math.abs(body.rotation().x) > .02 && Math.abs(body.rotation().x) < .17);
				case ROPE -> check(body.position().length() <= .71);
				case SLIDER -> check(Math.abs(body.position().x) <= .26 && Math.abs(body.position().y) < .001);
				case SPRING -> check(Math.abs(body.position().length() - .5) < .04);
			}
			world.detach(joint);
		}
		World world = new World(ZERO);
		RigidBody a = world.attach(1, BALL, ZERO, 1, 1);
		RigidBody b = world.attach(2, BALL, Shape.X.scale(2), 1, 1);
		Joint joint = world.connect(a, b, Shape.X, Shape.X, Shape.Y, Joint.Mode.FIXED).breaking(.1, 1);
		a.impulse(Shape.Y, ZERO);
		world.advance(.01);
		check(joint.broken());
		World orbit = new World(ZERO);
		RigidBody satellite = orbit.attach(3, BALL, Shape.X, 1, 1).motion(Shape.Y, ZERO);
		orbit.attachToBlock(satellite, Shape.X, ZERO, Shape.X, Joint.Mode.SPRING).length(.5);
		for (int i = 0; i < 20; i++) {
			orbit.advance(.05);
		}
		near(satellite.position().cross(satellite.velocity()).z, 1);
		check(satellite.position().length() > .5);
	}

	private static void mesh() {
		World world = new World(Shape.Y.scale(-10));
		SoftBody mesh = new SoftBody(List.of(Shape.Y, ZERO), .02).pin(0, true).edge(0, 1);
		world.addSoft(mesh);
		world.advance(.25);
		near(mesh.point(0).y, 1);
		check(Math.abs(mesh.point(1).y) < .01);
		mesh.configure(0, 0, 1.2, -1);
		mesh.impulse(1, Shape.X.scale(200));
		world.advance(.01);
		check(mesh.edges() == 0);
		world.removeSoft(mesh);
	}

	private static void near(double actual, double expected) {
		if (!(Math.abs(actual - expected) < 1e-5)) throw new AssertionError(actual + " != " + expected);
	}

	private static void check(boolean condition) {
		if (!condition) throw new AssertionError();
	}
}
