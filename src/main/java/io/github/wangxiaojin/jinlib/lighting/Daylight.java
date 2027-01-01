package io.github.wangxiaojin.jinlib.lighting;

import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.OptionalInt;
import java.util.function.ToDoubleFunction;

/** 同一世界的日照缓存。每帧先 update，再传给 DepthPass。卸载或换维度时 reset。 */
public final class Daylight implements ToDoubleFunction<Vec3> {
	private final Map<Long, OptionalInt> tops = new HashMap<>();
	private final Height height;
	private double last = Double.NEGATIVE_INFINITY;
	private double sun;
	private boolean sky;

	public Daylight(Height height) {
		this.height = java.util.Objects.requireNonNull(height);
	}

	public void reset() {
		last = Double.NEGATIVE_INFINITY;
		sun = 0;
		tops.clear();
	}

	public Daylight update(double now, long dayTicks, boolean overworld) {
		if (!Double.isFinite(now)) throw new IllegalArgumentException("Invalid time");
		if (sky == overworld && now >= last && now - last < .25) return this;
		last = now;
		sky = overworld;
		tops.clear();
		long distance = Math.abs((Math.floorMod(dayTicks, 24000) + 6000) % 24000 - 12000);
		double t = Math.max(0, Math.min(1, (distance - 5000) / 3000.0));
		sun = sky ? 1 - t * t * (3 - 2 * t) : 0;
		return this;
	}

	@Override
	public double applyAsDouble(Vec3 position) {
		if (sun == 0) return 1;
		int x = (int) Math.floor(position.x);
		int z = (int) Math.floor(position.z);
		long key = (long) x << 32 | Integer.toUnsignedLong(z);
		OptionalInt top = tops.computeIfAbsent(key, ignored -> height.top(x, z));
		return top.isPresent() && top.getAsInt() <= Math.floor(position.y) ? 1 - .6 * sun : 1;
	}

	@FunctionalInterface
	public interface Height {
		OptionalInt top(int x, int z);
	}
}
