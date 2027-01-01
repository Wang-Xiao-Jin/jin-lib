package io.github.wangxiaojin.jinlib.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4fc;

import java.util.Optional;

/** 每只手持有一个发射器。第一人称仅向手部批次提交，退出或切换视角时释放。 */
public final class HeldParticle implements AutoCloseable {
	private final Emitter emitter;
	private HeldItem.View view;
	private long frame;

	public HeldParticle(Emitter emitter) {
		this.emitter = java.util.Objects.requireNonNull(emitter);
	}

	public boolean update(long frame, HeldItem.View view, Matrix4fc model, Vec3 locator) {
		if (this.view == view && this.frame == frame) return false;
		if (this.view != view) {
			close();
		}
		this.frame = frame;
		this.view = java.util.Objects.requireNonNull(view);
		emitter.draw(view, HeldPose.locator(model, locator));
		return true;
	}

	/** 第一人称视图空间朝 -Z。保留屏幕投影，用于发射瞬间衔接世界轨迹。 */
	public static Optional<Vec3> project(Vec3 hand, double handFov, double sceneFov, double depth, Matrix4fc cameraToWorld) {
		if (!(handFov > 0 && handFov < 180 && sceneFov > 0 && sceneFov < 180 && depth > 0 && Double.isFinite(depth))) {
			throw new IllegalArgumentException("Invalid projection");
		}
		if (hand.z >= -.0001) return Optional.empty();
		double scale = depth * Math.tan(Math.toRadians(sceneFov * .5)) / (-hand.z * Math.tan(Math.toRadians(handFov * .5)));
		return Optional.of(HeldPose.locator(cameraToWorld, new Vec3(hand.x * scale, hand.y * scale, -depth)));
	}

	@Override
	public void close() {
		if (view == null) return;
		view = null;
		emitter.clear();
	}

	public interface Emitter {
		void draw(HeldItem.View view, Vec3 locator);
		void clear();
	}
}
