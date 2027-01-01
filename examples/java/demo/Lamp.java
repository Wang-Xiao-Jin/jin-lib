package demo;

import io.github.wangxiaojin.jinlib.lighting.DepthPass;
import io.github.wangxiaojin.jinlib.lighting.DynamicLights;
import net.minecraft.world.phys.Vec3;

/** 每个客户端世界持有一个实例。 */
public final class Lamp implements AutoCloseable {
	private static final DynamicLights.Profile WARM = new DynamicLights.Profile(4, .75, .08, .25, 0xffb750, true);
	private final DynamicLights scene = new DynamicLights();
	private final DepthPass pass = new DepthPass();

	/** 从逻辑刻调用，now 是游戏秒。 */
	public void tick(Vec3 bulb, Vec3 direction, double now) {
		scene.add("bulb", WARM, bulb, now);
		scene.spot("spot", WARM, bulb, direction, 6, 42, .4, now);
	}

	/** 从渲染线程的实体与方块实体提交后调用。 */
	public void draw(DepthPass.Target target, Vec3 eye, double now) {
		pass.render(scene, target, eye, now, point -> 1);
	}

	@Override
	public void close() {
		scene.clear();
		pass.close();
	}
}
