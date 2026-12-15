package dev.vlown;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.joml.Matrix4f;

/** Moves block entity parts together with the wind on their block. */
public final class SwayPose {
	private SwayPose() {
	}

	/** Swings a rigid model around a pivot above it, downwind. The pose must be at the block origin. */
	public static void swing(PoseStack pose, BlockPos pos, int flags, float pivotY) {
		swing(pose, pos, flags, pivotY, 1.0F);
	}

	/** Same, with the angle multiplied by gain: short pendulums need a wider angle to move visibly. */
	public static void swing(PoseStack pose, BlockPos pos, int flags, float pivotY, float gain) {
		float[] wind = wind(pos, flags);
		if (wind == null) {
			return;
		}
		float length = (float) Math.hypot(wind[0], wind[1]);
		if (length < 1.0E-5F) {
			return;
		}
		pose.mulPose(new Matrix4f().translate(0.5F, pivotY, 0.5F)
				.rotate((Sway.kind(flags) == Sway.POST ? -1.0F : 1.0F) * length * Sway.ANGLE * gain, -wind[1] / length, 0.0F, wind[0] / length)
				.translate(-0.5F, -pivotY, -0.5F));
	}

	private static float[] wind(BlockPos pos, int flags) {
		ClientLevel level = Minecraft.getInstance().level;
		if (level == null || flags == 0) {
			return null;
		}
		// Matches GameTime in the Globals block.
		float seconds = (level.getGameTime() % 24000L + WaterInteraction.partialTick) / 20.0F;
		return Sway.wind(flags, pos.getX() + 0.5, pos.getZ() + 0.5, seconds);
	}
}
