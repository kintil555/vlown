package dev.vlown;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CaveVinesBlock;
import net.minecraft.world.level.block.CaveVinesPlantBlock;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.HangingMossBlock;
import net.minecraft.world.level.block.HangingRootsBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.MangrovePropaguleBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TwistingVinesBlock;
import net.minecraft.world.level.block.TwistingVinesPlantBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.WallHangingSignBlock;
import net.minecraft.world.level.block.WeepingVinesBlock;
import net.minecraft.world.level.block.WeepingVinesPlantBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Which blocks the wind moves. The result uses the MeshFlags layout: type byte = LEAVES, kind (bits 2-4) and
 * column depth (bits 5-6); data byte = strength (high nibble) and speed (low nibble).
 */
public final class Sway {
	public static final int FOLIAGE = 0;
	/** Soft plants: bend, anchored at the bottom. */
	public static final int GROUND = 1;
	/** Soft plants: bend, anchored at the top. */
	public static final int HANGING = 2;
	/** Solid hanging objects (chain, lantern, ceiling hanging sign): the whole column swings like a pendulum. */
	public static final int SWING = 3;
	/** Wall hanging sign: the bar stays, the chains and the board swing below it. */
	public static final int WALL_HANGING = 4;
	/** Standing sign: the whole sign tilts downwind around its base, without bending. */
	public static final int POST = 5;

	/** SWING and HANGING for a block that glows (see Bloom). They move exactly like the plain kinds. */
	public static final int SWING_GLOW = 6;
	public static final int HANGING_GLOW = 7;

	/** Height above the anchor, in blocks, after which the bend stops growing. Same value as in sway.glsl. */
	private static final float MAX_HEIGHT = 2.5F;
	/** Local height of the bar of a wall hanging sign; everything below it swings. Same value as in sway.glsl. */
	public static final float WALL_BAR = 0.875F;
	/** Radians of swing per unit of wind offset. Same value as in sway.glsl. */
	public static final float ANGLE = 0.6F;
	/** The bell body hangs only 0.6 blocks below its bar, so its angle is widened to be as visible as a chain. */
	public static final float BELL_GAIN = 3.0F;
	/** Longest swinging column that stays joined. */
	private static final int MAX_DEPTH = 6;

	private Sway() {
	}

	public static int flags(BlockGetter level, BlockPos pos, BlockState state) {
		Config c = Config.get();
		Block block = state.getBlock();
		if (block instanceof LeavesBlock) {
			return c.leafSway ? pack(FOLIAGE, 0, 1.0F) : 0;
		}
		if (!c.plantSway || !state.getFluidState().isEmpty()) {
			return 0;
		}
		if (block instanceof WallHangingSignBlock) {
			return pack(WALL_HANGING, 0, 1.0F);
		}
		if (isSwing(state)) {
			return pack(SWING, swingDepth(level, pos), 1.0F);
		}
		float hanging = hangingScale(state);
		if (hanging > 0.0F) {
			return pack(HANGING, depth(level, pos, Direction.UP, true), hanging);
		}
		if (block instanceof StandingSignBlock) {
			return pack(POST, 0, 0.5F);
		}
		if (isGroundPlant(state)) {
			return pack(GROUND, depth(level, pos, Direction.DOWN, false), 1.0F);
		}
		return 0;
	}

	/** For the bell body only: the frame is a block and must stay still. */
	public static int bell() {
		return Config.get().plantSway ? pack(SWING, 0, 1.0F) : 0;
	}

	public static boolean isSwing(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof LanternBlock) {
			return state.getValue(LanternBlock.HANGING);
		}
		if (block instanceof ChainBlock) {
			return state.getValue(ChainBlock.AXIS) == Direction.Axis.Y;
		}
		return block instanceof CeilingHangingSignBlock;
	}

	/** Local height, relative to this block, of the point the swinging column hangs from. */
	public static float pivotY(int flags) {
		return switch (kind(flags)) {
			case WALL_HANGING -> WALL_BAR;
			case POST -> 0.0F;
			default -> 1.0F + (flags >> 5 & 7);
		};
	}

	/** Strength relative to foliage, or 0 when the block is not a soft hanging plant. */
	private static float hangingScale(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof MangrovePropaguleBlock) {
			return state.getValue(MangrovePropaguleBlock.HANGING) ? 0.6F : 0.0F;
		}
		// Vines lie flat against walls, so they only move a little to stay clear of the block behind them.
		if (block instanceof VineBlock) {
			return 0.3F;
		}
		return block instanceof HangingRootsBlock || block instanceof SporeBlossomBlock
				|| block instanceof WeepingVinesBlock || block instanceof WeepingVinesPlantBlock
				|| block instanceof CaveVinesBlock || block instanceof CaveVinesPlantBlock
				|| block instanceof HangingMossBlock ? 1.0F : 0.0F;
	}

	private static boolean isGroundPlant(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof MangrovePropaguleBlock) {
			return !state.getValue(MangrovePropaguleBlock.HANGING);
		}
		return block instanceof VegetationBlock && !(block instanceof LilyPadBlock)
				|| block instanceof SugarCaneBlock || block instanceof TwistingVinesBlock
				|| block instanceof TwistingVinesPlantBlock;
	}

	private static int swingDepth(BlockGetter level, BlockPos pos) {
		BlockPos.MutableBlockPos next = pos.mutable();
		int depth = 0;
		while (depth < MAX_DEPTH && isSwing(level.getBlockState(next.move(Direction.UP)))) {
			depth++;
		}
		return depth;
	}

	/** Number of blocks of the same column between this one and its anchor, so segments stay joined. */
	private static int depth(BlockGetter level, BlockPos pos, Direction towardsAnchor, boolean hanging) {
		BlockPos.MutableBlockPos next = pos.mutable();
		int depth = 0;
		while (depth < MAX_DEPTH) {
			BlockState state = level.getBlockState(next.move(towardsAnchor));
			if (!(hanging ? hangingScale(state) > 0.0F || isSwing(state) : isGroundPlant(state))) {
				break;
			}
			depth++;
		}
		return depth;
	}

	private static int pack(int kind, int depth, float scale) {
		Config c = Config.get();
		int strength = Math.min(15, Math.round(c.leafStrength * scale));
		return MeshFlags.LEAVES | kind << 2 | depth << 5 | (strength << 4 | c.leafSpeed) << 8;
	}

	public static int kind(int flags) {
		int kind = flags >> 2 & 7;
		return kind == SWING_GLOW ? SWING : kind == HANGING_GLOW ? HANGING : kind;
	}

	/** How far a point at block-local height y leans, in multiples of the wind offset. Soft plants only. */
	public static float height(int flags, float y) {
		int depth = flags >> 5 & 7;
		float height = switch (kind(flags)) {
			case GROUND -> depth + y;
			case HANGING -> depth + 1.0F - y;
			default -> 0.0F;
		};
		return Math.clamp(height, 0.0F, MAX_HEIGHT);
	}

	/** Wind offset at a point, using the settings of the sway shader. Returns x and z. */
	public static float[] windAt(double worldX, double worldZ, float seconds) {
		Config c = Config.get();
		return wind((c.leafStrength << 4 | c.leafSpeed) << 8, worldX, worldZ, seconds);
	}

	/** Java twin of vlownWind in sway.glsl, for parts drawn by block entity renderers. Returns x and z. */
	public static float[] wind(int flags, double worldX, double worldZ, float seconds) {
		final double step = Math.PI * 2.0 / 1024.0;
		double x = Math.floorMod((long) Math.floor(worldX), 1024L) + (worldX - Math.floor(worldX));
		double z = Math.floorMod((long) Math.floor(worldZ), 1024L) + (worldZ - Math.floor(worldZ));
		int data = flags >> 8;
		double strength = (data >> 4 & 15) / 15.0 * 0.3;
		double t = seconds * (0.5 + (data & 15) * 0.22);
		double wave = 0.5 + 0.5 * Math.sin(x * (74.0 * step) + z * (30.0 * step) - t * 1.1);
		double phase = x * (41.0 * step) + z * (67.0 * step);
		double along = strength * (0.2 + 0.8 * wave * wave + 0.2 * Math.sin(t * 2.3 + phase));
		double across = strength * 0.2 * Math.sin(t * 1.7 + phase * 2.0);
		return new float[] {(float) (along * 0.93 - across * 0.37), (float) (along * 0.37 + across * 0.93)};
	}
}
