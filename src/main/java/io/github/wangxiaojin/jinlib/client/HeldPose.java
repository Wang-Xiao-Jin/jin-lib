package io.github.wangxiaojin.jinlib.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;

/** 模型坐标按 16 单位一格。右手为基准，左手镜像握点和偏航、翻滚。 */
public record HeldPose(Vec3 wrist, Vec3 grip, double yaw, double pitch, double roll, float scale) {
	public HeldPose {
		if (!(scale > 0 && Float.isFinite(scale) && Double.isFinite(yaw + pitch + roll + wrist.lengthSqr() + grip.lengthSqr()))) {
			throw new IllegalArgumentException("Invalid grip");
		}
	}

	/** 在原生手臂动画之后应用。输入矩阵不会被修改，返回矩阵接受模型单位。 */
	public Matrix4f matrix(Matrix4fc arm, boolean left) {
		int side = left ? -1 : 1;
		return new Matrix4f(arm).translate((float) wrist.x * side / 16, (float) wrist.y / 16, (float) wrist.z / 16)
				.rotateYXZ((float) Math.toRadians(side * yaw), (float) Math.toRadians(pitch), (float) Math.toRadians(side * roll))
				.scale(scale / 16).translate((float) -grip.x, (float) -grip.y, (float) -grip.z);
	}

	public static Vec3 locator(Matrix4fc model, Vec3 point) {
		Vector3f v = model.transformPosition(new Vector3f((float) point.x, (float) point.y, (float) point.z));
		return new Vec3(v.x, v.y, v.z);
	}
}
