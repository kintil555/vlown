package dev.vlown;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Per-face data stored in the two unused bytes of the 26.4 terrain vertex.
 * type byte: bits 0-1 type; for water bits 2-5 hold the top four bits of the corner data.
 * data byte: water = shore distance of the four face corners, 3 bits each (12 bits with the type byte bits);
 * leaves = strength (high nibble) and speed (low nibble).
 * Dither size and foam width are not stored here; they reach the shaders through the Globals block.
 * The terrain shaders (vanilla and Sodium) decode the same layout.
 */
public final class MeshFlags {
	public static final int LEAVES = 1;
	public static final int WATER_TOON = 2;
	public static final int WATER_PLAIN = 3;

	/** Value for the face being meshed on this thread: low byte type, next byte data. 0 means none. */
	public static final ThreadLocal<int[]> CURRENT = ThreadLocal.withInitial(() -> new int[1]);

	private MeshFlags() {
	}

	/**
	 * Distance from each corner of the block's top face to the nearest solid block at the same height, 3 bits per
	 * corner in the order (0,0), (1,0), (0,1), (1,1) as x then z, where 7 is touching and 0 is 2 blocks or more.
	 * Neighbouring faces share corners, so the foam is continuous across blocks.
	 */
	public static int shoreCorners(BlockAndTintGetter level, BlockPos pos) {
		boolean[] solid = new boolean[25];
		boolean any = false;
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		for (int dz = -2; dz <= 2; dz++) {
			for (int dx = -2; dx <= 2; dx++) {
				if (dx == 0 && dz == 0) {
					continue;
				}
				neighbor.setWithOffset(pos, dx, 0, dz);
				BlockState other = level.getBlockState(neighbor);
				if (!other.getFluidState().is(FluidTags.WATER) && !other.getCollisionShape(level, neighbor).isEmpty()) {
					solid[(dz + 2) * 5 + dx + 2] = true;
					any = true;
				}
			}
		}
		if (!any) {
			return 0;
		}
		int bits = 0;
		for (int cz = 0; cz < 2; cz++) {
			for (int cx = 0; cx < 2; cx++) {
				double best = 2.0;
				for (int gz = -2; gz <= 2; gz++) {
					for (int gx = -2; gx <= 2; gx++) {
						if (!solid[(gz + 2) * 5 + gx + 2]) {
							continue;
						}
						int ddx = gx >= cx ? gx - cx : cx - gx - 1;
						int ddz = gz >= cz ? gz - cz : cz - gz - 1;
						best = Math.min(best, Math.sqrt(ddx * ddx + ddz * ddz));
					}
				}
				int q = Math.max(0, 7 - (int) Math.floor(best * 4.0 + 0.5));
				bits |= q << 3 * (cx + 2 * cz);
			}
		}
		return bits;
	}

	public static int leaves() {
		Config c = Config.get();
		if (!c.leafSway) {
			return 0;
		}
		return LEAVES | (c.leafStrength << 4 | c.leafSpeed) << 8;
	}

	public static int water(int corners) {
		Config c = Config.get();
		int bits = c.foam ? corners : 0;
		int type = c.toonWater ? WATER_TOON : WATER_PLAIN;
		return type | (bits >> 8 & 0xF) << 2 | (bits & 0xFF) << 8;
	}
}
