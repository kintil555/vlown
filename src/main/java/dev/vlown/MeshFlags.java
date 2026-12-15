package dev.vlown;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Per-face data stored in the two unused bytes of the 26.4 terrain vertex.
 * type byte: bits 0-1 type; for wind sway bits 2-4 are the kind and bits 5-6 the column depth (see Sway).
 * data byte: water = one bit per solid neighbour;
 * sway = strength (high nibble) and speed (low nibble).
 * Dither size and foam width are not stored here; they reach the shaders through the Globals block.
 * The terrain shaders (vanilla and Sodium) decode the same layout.
 */
public final class MeshFlags {
	public static final int LEAVES = 1;
	public static final int WATER_TOON = 2;
	public static final int WATER_PLAIN = 3;

	/**
	 * [0] = value for the face being meshed on this thread: low byte type, next byte data, 0 means none.
	 * [1..3] = float bits of the block's Y, X and Z in the section, used by the Sodium path.
	 */
	public static final ThreadLocal<int[]> CURRENT = ThreadLocal.withInitial(() -> new int[4]);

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

	/** Open sides of a block, in the order W, E, N, S, down, up. Used for the rim light lines. */
	private static final int[][] SIDES = {{-1, 0, 0}, {1, 0, 0}, {0, 0, -1}, {0, 0, 1}, {0, -1, 0}, {0, 1, 0}};

	/** Flags of a block: wind sway if it has any, else the rim light edges of a full block. */
	public static int block(BlockGetter level, BlockPos pos, BlockState state) {
		int flags = Sway.flags(level, pos, state);
		return flags != 0 ? flags : edges(level, pos, state);
	}

	/**
	 * Type 0 with bits 2-7 of the type byte set: one bit per side of a full block that is not covered by another full
	 * block, in the order W, E, N, S, down, up. The shader draws a thin bright line on the edges of a face that lie
	 * on such a side, so only the outer edges of shapes are lit and flat ground stays clean.
	 */
	public static int edges(BlockGetter level, BlockPos pos, BlockState state) {
		if (!Config.get().rim || state.getBlock() instanceof LeavesBlock || !state.isCollisionShapeFullBlock(level, pos)) {
			return 0;
		}
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		int bits = 0;
		for (int i = 0; i < SIDES.length; i++) {
			neighbor.setWithOffset(pos, SIDES[i][0], SIDES[i][1], SIDES[i][2]);
			if (!level.getBlockState(neighbor).isCollisionShapeFullBlock(level, neighbor)) {
				bits |= 1 << i;
			}
		}
		return bits << 2;
	}

	public static int water(int neighbors) {
		Config c = Config.get();
		int bits = c.foam ? neighbors : 0;
		int type = c.toonWater ? WATER_TOON : WATER_PLAIN;
		return type | bits << 8;
	}
}
