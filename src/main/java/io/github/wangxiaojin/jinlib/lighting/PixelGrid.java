package io.github.wangxiaojin.jinlib.lighting;

import net.minecraft.world.phys.Vec3;

/** 与网易深度光照共用的 24 位参数布局。fixed 为按整个光源跨度划分，否则按每格划分。 */
public record PixelGrid(int pixels, boolean fixed, boolean worldAnchor, boolean smooth) {
	public PixelGrid {
		if (pixels < 2 || pixels > 128 || Integer.bitCount(pixels) != 1) {
			throw new IllegalArgumentException("Expected 2, 4, 8, 16, 32, 64 or 128");
		}
	}

	void encode(float[] data, int offset, Vec3 origin, Vec3 eye, double span, double volume) {
		int flags = Integer.numberOfTrailingZeros(pixels) * 8 + (fixed ? 4 : 0) + (worldAnchor ? 2 : 0) + (smooth ? 1 : 0);
		int packed = flags * 64 + (int) Math.round(Math.sqrt(volume) * 31.5);
		if (worldAnchor) {
			double step = (fixed ? span : 1) / pixels;
			packed = axis(data, offset, packed, origin.x, eye.x, step);
			packed = axis(data, offset + 1, packed, origin.y, eye.y, step);
			packed = axis(data, offset + 2, packed, origin.z, eye.z, step);
		} else {
			packed *= 4096;
		}
		data[offset + 10] = packed;
	}

	private static int axis(float[] data, int index, int packed, double coord, double eye, double step) {
		long subpixel = Math.round(coord / step * 16);
		data[index] = (float) (Math.floorDiv(subpixel, 16) * step - eye);
		return packed * 16 + Math.floorMod(subpixel, 16);
	}
}
