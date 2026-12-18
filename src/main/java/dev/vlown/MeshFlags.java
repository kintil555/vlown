package dev.vlown;

import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Per-face data stored in the two unused bytes of the 26.4 terrain vertex.
 * type byte: bits 0-1 type; for wind sway bits 2-4 are the kind and bits 5-6 the column depth (see Sway).
 * water keeps the flow direction in bits 2-7 (see flowCode);
 * data byte: water = one bit per solid neighbour;
 * bit 2 of type 0 marks a glowing block (see Bloom);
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
		if (!Config.get().foam) {
			return 0;
		}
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

	/** Horizontal flow as 1..32 (angle steps from +X towards +Z), 0 for still water. */
	public static int flowCode(Vec3 flow) {
		if (flow.x == 0.0 && flow.z == 0.0) {
			return 0;
		}
		return 1 + Math.floorMod((int) Math.round(Math.atan2(flow.z, flow.x) * 16.0 / Math.PI), 32);
	}

	public static int water(int neighbors, int flow) {
		Config c = Config.get();
		int bits = c.foam ? neighbors : 0;
		int type = c.toonWater ? WATER_TOON : WATER_PLAIN;
		return type | (c.foam ? flow << 2 : 0) | bits << 8;
	}
}
