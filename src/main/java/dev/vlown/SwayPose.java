package dev.vlown;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;

/** Shears a block entity's pose the same way the chunk shader bends its block, so both move together. */
public final class SwayPose {
	private SwayPose() {
	}

	/** The pose must be at the block origin. anchorY is the block-local height that does not move. */
	public static void apply(PoseStack pose, BlockPos pos, int flags, float anchorY) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || flags == 0) {
			return;
		}
		// Matches GameTime in the Globals block.
		float seconds = (level.getGameTime() % 24000L + WaterInteraction.partialTick) / 20.0F;
		float[] wind = Sway.wind(flags, pos.getX() + 0.5, pos.getZ() + 0.5, seconds);
		float sign = Sway.kind(flags) == Sway.GROUND ? 1.0F : -1.0F;
		float depth = flags >> 4 & 7;
		float x = wind[0] * sign;
		float z = wind[1] * sign;
		// x' = x + wind * (depth + sign * (y - anchorY))
		pose.mulPose(new Matrix4f().m10(x).m12(z)
				.m30(wind[0] * depth - x * anchorY).m32(wind[1] * depth - z * anchorY));
	}
}
