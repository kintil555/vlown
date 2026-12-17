package dev.vlown;

import java.util.Set;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Marks the faces of bright blocks for the bloom post effect, inside the MeshFlags type byte: without sway it is bit 2
 * (type 0); a swaying block moves its kind to SWING_GLOW or HANGING_GLOW, because bits 2-7 are all in use there.
 * The terrain shaders turn the mark into a reserved alpha value on the bright texels.
 */
public final class Bloom {
	/** Lowest light emission that blooms: lanterns, lava, froglights, glowstone, torches; not redstone torches. */
	private static final int MIN_EMISSION = 10;
	private static final int GLOW = 4;
	private static final int SOFT_GLOW = 8;
	/** With SOFT_GLOW: only a slight glow, and no self-lit texels. */
	private static final int FAINT = 16;
	/** Ice gives off little or no light, so it only shimmers. */
	private static final Set<Block> FAINT_BLOCKS = Set.of(Blocks.ICICLE, Blocks.ICE_CRYSTAL);
	/** Dim or unlit blocks with glowing details; the shader picks those texels by colour. None of them sways. */
	private static final Set<Block> SOFT = Set.of(Blocks.MAGMA_BLOCK, Blocks.CRYING_OBSIDIAN,
			Blocks.AMETHYST_BLOCK, Blocks.BUDDING_AMETHYST, Blocks.AMETHYST_CLUSTER, Blocks.LARGE_AMETHYST_BUD,
			Blocks.MEDIUM_AMETHYST_BUD, Blocks.SMALL_AMETHYST_BUD,
			Blocks.SCULK, Blocks.SCULK_VEIN, Blocks.SCULK_SENSOR, Blocks.CALIBRATED_SCULK_SENSOR,
			Blocks.SCULK_CATALYST, Blocks.SCULK_SHRIEKER);

	private Bloom() {
	}

	public static int mark(BlockState state, int flags) {
		if (!Config.get().bloom) {
			return flags;
		}
		if (FAINT_BLOCKS.contains(state.getBlock())) {
			return (flags & 3) == 0 ? flags | SOFT_GLOW | FAINT : flags;
		}
		if (SOFT.contains(state.getBlock())) {
			return (flags & 3) == 0 ? flags | SOFT_GLOW : flags;
		}
		if (state.getLightEmission() < MIN_EMISSION) {
			return flags;
		}
		if ((flags & 3) == 0) {
			return flags | GLOW;
		}
		int kind = flags >> 2 & 7;
		if (kind == Sway.SWING) {
			return flags & ~(7 << 2) | Sway.SWING_GLOW << 2;
		}
		if (kind == Sway.HANGING) {
			return flags & ~(7 << 2) | Sway.HANGING_GLOW << 2;
		}
		return flags;
	}
}
