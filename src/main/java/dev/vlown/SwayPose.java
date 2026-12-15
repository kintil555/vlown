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

	/** Moves sign text exactly like the board it is written on. The pose must be at the block origin. */
	public static void sign(PoseStack pose, BlockPos pos, int flags) {
		float[] wind = wind(pos, flags);
		if (wind == null) {
			return;
		}
		// A height on the board: low for hanging signs, above the post for standing ones.
		float height = Sway.height(flags, Sway.kind(flags) == Sway.POST ? 1.0F : 0.25F);
		pose.translate(wind[0] * height, 0.0F, wind[1] * height);
	}

	/** Swings a rigid model around a pivot above it, downwind. The pose must be at the block origin. */
	public static void swing(PoseStack pose, BlockPos pos, int flags, float pivotY) {
		float[] wind = wind(pos, flags);
		if (wind == null) {
			return;
		}
		float length = (float) Math.hypot(wind[0], wind[1]);
		if (length < 1.0E-5F) {
			return;
		}
		pose.mulPose(new Matrix4f().translate(0.5F, pivotY, 0.5F)
				.rotate(length * Sway.ANGLE, -wind[1] / length, 0.0F, wind[0] / length)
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
