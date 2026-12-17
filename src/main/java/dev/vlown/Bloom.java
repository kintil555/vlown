package dev.vlown;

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

	private Bloom() {
	}

	public static int mark(BlockState state, int flags) {
		if (!Config.get().bloom || state.getLightEmission() < MIN_EMISSION) {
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
