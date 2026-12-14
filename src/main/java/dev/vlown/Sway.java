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
	/* From here on the kinds are solid objects: only their link (chain, post) leans, the body moves unchanged. */
	public static final int CHAIN = 3;
	/** Hanging lantern or ceiling hanging sign: the chain leans, the body below it moves as one piece. */
	public static final int DROP = 4;
	/** Wall hanging sign: the bar stays, the chains lean, the board moves as one piece. */
	public static final int WALL_HANGING = 5;
	/** Standing sign: the post leans, the board moves as one piece. */
	public static final int POST = 6;

	/** Height above the anchor, in blocks, after which the bend stops growing. Same values as in sway.glsl. */
	private static final float MAX_HEIGHT = 2.5F;
	private static final float WALL_BAR = 0.875F;
	/** Lengths of the flexible parts, measured on the vanilla block models. */
	private static final float WALL_LINK = 0.25F;
	private static final float DROP_LINK = 0.375F;
	private static final float POST_LENGTH = 0.5833F;
	/** Lean of a chain per block of its length. */
	private static final float CHAIN_LEAN = 0.3F;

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
			return pack(WALL_HANGING, 0, 1.5F);
		}
		float hanging = hangingScale(state);
		if (hanging > 0.0F) {
			int kind = block instanceof ChainBlock ? CHAIN
					: block instanceof LanternBlock || block instanceof CeilingHangingSignBlock ? DROP : HANGING;
			return pack(kind, depth(level, pos, Direction.UP, true), hanging);
		}
		if (block instanceof StandingSignBlock) {
			return pack(POST, 0, 0.25F);
		}
		if (isGroundPlant(state)) {
			return pack(GROUND, depth(level, pos, Direction.DOWN, false), 1.0F);
		}
		return 0;
	}

	/** For the bell body only: the frame is a block and must stay still. */
	public static int bell() {
		return Config.get().plantSway ? pack(HANGING, 0, 0.4F) : 0;
	}

	/** Strength relative to foliage, or 0 when the block does not hang. */
	private static float hangingScale(BlockState state) {
		Block block = state.getBlock();
		if (block instanceof LanternBlock) {
			return state.getValue(LanternBlock.HANGING) ? 1.5F : 0.0F;
		}
		if (block instanceof ChainBlock) {
			return state.getValue(ChainBlock.AXIS) == Direction.Axis.Y ? 1.5F : 0.0F;
		}
		if (block instanceof CeilingHangingSignBlock) {
			return 1.5F;
		}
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

	/** Number of blocks of the same column between this one and its anchor, so segments stay joined. */
	private static int depth(BlockGetter level, BlockPos pos, Direction towardsAnchor, boolean hanging) {
		BlockPos.MutableBlockPos next = pos.mutable();
		int depth = 0;
		while (depth < 3) {
			BlockState state = level.getBlockState(next.move(towardsAnchor));
			if (!(hanging ? hangingScale(state) > 0.0F : isGroundPlant(state))) {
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
		return flags >> 2 & 7;
	}

	/** How far a point at block-local height y leans, in multiples of the wind offset. */
	public static float height(int flags, float y) {
		int depth = flags >> 5 & 3;
		float height = switch (kind(flags)) {
			case GROUND -> depth + y;
			case HANGING -> depth + 1.0F - y;
			case CHAIN -> CHAIN_LEAN * (depth + 1.0F - y);
			case DROP -> CHAIN_LEAN * depth + Math.clamp(1.0F - y, 0.0F, DROP_LINK);
			case WALL_HANGING -> Math.clamp(WALL_BAR - y, 0.0F, WALL_LINK);
			case POST -> Math.min(y, POST_LENGTH);
			default -> 0.0F;
		};
		return Math.clamp(height, 0.0F, MAX_HEIGHT);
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
