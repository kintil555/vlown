package dev.vlown;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Per-face data stored in the two unused bytes of the 26.4 terrain vertex.
 * type byte: bits 0-1 type; for water bits 2-5 are unused.
 * data byte: water = one bit per solid neighbour;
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

	private static final int[][] NEIGHBORS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}};

	private MeshFlags() {
	}

	/**
	 * One bit per solid neighbour at the same height, in the order W, E, N, S, NW, NE, SW, SE.
	 * The shader turns this into an exact per-pixel distance to the block sides.
	 */
	public static int shoreNeighbors(BlockAndTintGetter level, BlockPos pos) {
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		int bits = 0;
		for (int i = 0; i < NEIGHBORS.length; i++) {
			neighbor.setWithOffset(pos, NEIGHBORS[i][0], 0, NEIGHBORS[i][1]);
			BlockState other = level.getBlockState(neighbor);
			if (!other.getFluidState().is(FluidTags.WATER) && !other.getCollisionShape(level, neighbor).isEmpty()) {
				bits |= 1 << i;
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

	public static int water(int neighbors) {
		Config c = Config.get();
		int bits = c.foam ? neighbors : 0;
		int type = c.toonWater ? WATER_TOON : WATER_PLAIN;
		return type | bits << 8;
	}
}
