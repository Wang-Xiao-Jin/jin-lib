package demo;

import io.github.wangxiaojin.jinlib.physics.Joint;
import io.github.wangxiaojin.jinlib.physics.RigidBody;
import io.github.wangxiaojin.jinlib.physics.Shape;
import io.github.wangxiaojin.jinlib.physics.SoftBody;
import io.github.wangxiaojin.jinlib.physics.World;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;

import java.util.List;
import java.util.Optional;

/** 一个独立模拟器。宿主在维度创建时构造，在服务端每刻调用一次 tick。 */
public class Playground {
	private static final int TERRAIN = 1;
	private static final int PROP = 2;
	private static final int SENSOR = 4;
	private final World world = new World(new Vec3(0, -20, 0));
	private final RigidBody ball;

	public Playground() {
		world.attach("ground", Shape.box(12, 1, 12), new Vec3(0, -.5, 0), 0, TERRAIN).filters(-1, TERRAIN);
		ball = world.attach("ball", Shape.sphere(.3), new Vec3(0, 3, 0), 1, PROP).filters(-1, PROP);
		world.attach("goal", Shape.box(2, .2, 2), new Vec3(0, 1, 0), 0, SENSOR).filters(PROP, 0);
		world.pair(PROP, SENSOR, World.Response.TRIGGER);
		Vec3 anchor = new Vec3(3, 2, 0);
		RigidBody door = world.attach("door", Shape.box(1, 2, .2), anchor.add(.5, 0, 0), 2, PROP);
		world.attachToBlock(door, anchor, anchor, new Vec3(0, 1, 0), Joint.Mode.HINGE).limits(-1.4, 1.4);
		world.addSoft(new SoftBody(List.of(anchor, anchor.add(0, -1, 0)), .02)
				.pin(0, true).edge(0, 1).configure(.0001, .4, 2, TERRAIN));
	}

	public Vec3 tick() {
		world.advance(.05);
		return ball.position();
	}

	public Optional<Vec3> placement(Vec3 eye, Vec3 forward) {
		return world.raycast(eye, forward, 6, TERRAIN).flatMap(pick ->
				world.fitFace(Shape.capsule(.2, .6), new Quaterniond(), pick.hit().point(),
						pick.hit().normal(), TERRAIN | PROP));
	}
}
