package io.github.wangxiaojin.jinlib.client;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** 每个可见角色的每只手独立使用。物品、视角与模型均由宿主提供。 */
public final class HeldItem<K> implements AutoCloseable {
	private final Map<K, Map<View, Binding>> bindings = new HashMap<>();
	private Binding active;

	public void bind(K item, View view, HeldPose pose, Consumer<Matrix4f> model, Vec3 locator, HeldParticle particle) {
		Binding value = new Binding(Objects.requireNonNull(pose), Objects.requireNonNull(model),
				Objects.requireNonNull(locator), particle);
		Map<View, Binding> poses = bindings.computeIfAbsent(Objects.requireNonNull(item), key -> new EnumMap<>(View.class));
		if (poses.putIfAbsent(view, value) != null) throw new IllegalArgumentException("Duplicate hand binding");
	}

	/** 每帧由当前视角对应的渲染事件调用。空手、无绑定或 UI 时返回 false，让原版继续绘制。 */
	public boolean draw(K item, View view, boolean left, long frame, Matrix4fc arm) {
		Map<View, Binding> poses = bindings.get(item);
		Binding next = poses == null ? null : poses.get(view);
		if (active != next) {
			close();
		}
		if (next == null) return false;
		active = next;
		Matrix4f matrix = next.pose.matrix(arm, left);
		next.model.accept(new Matrix4f(matrix));
		if (next.particle != null) {
			next.particle.update(frame, view, matrix, next.locator);
		}
		return true;
	}

	@Override
	public void close() {
		Binding previous = active;
		active = null;
		if (previous != null && previous.particle != null) {
			previous.particle.close();
		}
	}

	public enum View { FIRST_PERSON, THIRD_PERSON }

	private record Binding(HeldPose pose, Consumer<Matrix4f> model, Vec3 locator, HeldParticle particle) {}
}
