package io.github.wangxiaojin.jinlib.client;

import net.minecraft.world.phys.Vec3;

/** 每位本地骑手一份。相机判碰留给游戏，位移基于每帧未修改的原始位置。 */
public final class MountCamera implements AutoCloseable {
	private final Vec3 offset;
	private final boolean inversion;
	private final Adapter adapter;
	private double pitch;
	private double lastPitch;
	private boolean active;

	public MountCamera(Adapter adapter, Vec3 offset, boolean inversion) {
		this.adapter = java.util.Objects.requireNonNull(adapter);
		this.offset = offset;
		this.inversion = inversion;
	}

	/** 输入为玩家俯仰和偏航角，单位度。前置第三人称单独反转。 */
	public Pose update(Vec3 base, double playerPitch, double yaw, boolean front) {
		if (!Double.isFinite(playerPitch + yaw + base.lengthSqr())) throw new IllegalArgumentException("Invalid camera pose");
		if (!active) {
			adapter.capture();
		}
		active = true;
		boolean inverted = Math.abs(pitch) > 90;
		if (inversion && inverted) {
			pitch = wrap(pitch + playerPitch - lastPitch);
			if (Math.abs(pitch) <= 90.1) {
				pitch = Math.copySign(Math.min(88, Math.abs(pitch)), pitch);
			}
		} else {
			pitch = inversion && Math.abs(playerPitch) >= 89.7 ? Math.copySign(92, playerPitch) : playerPitch;
		}
		lastPitch = playerPitch;
		inverted = Math.abs(pitch) > 90;
		double physical = inverted ? Math.copySign(180 - Math.abs(pitch), pitch) : pitch;
		Pose pose = new Pose(base.add(offset), front ? -physical : physical,
				wrap(yaw + (inverted ? 180 : 0) + (front ? 180 : 0)), inverted ? 180 : 0);
		adapter.apply(pose);
		return pose;
	}

	private static double wrap(double degrees) {
		return degrees - 360 * Math.floor((degrees + 180) / 360);
	}

	@Override
	public void close() {
		if (!active) return;
		active = false;
		pitch = 0;
		adapter.restore();
	}

	public record Pose(Vec3 position, double pitch, double yaw, double roll) {}

	public interface Adapter {
		void capture();
		void apply(Pose pose);
		void restore();
	}
}
