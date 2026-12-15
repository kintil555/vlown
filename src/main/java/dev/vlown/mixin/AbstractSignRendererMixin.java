package dev.vlown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vlown.Sway;
import dev.vlown.SwayPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.AbstractSignRenderer;
import net.minecraft.client.renderer.blockentity.state.SignRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The sign board is part of the chunk mesh, the text is not: bend the text along with the board. */
@Mixin(AbstractSignRenderer.class)
abstract class AbstractSignRendererMixin {
	@Inject(method = "submit(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
	private void vlown$sway(SignRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		poseStack.pushPose();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		BlockState block = minecraft.level.getBlockState(state.blockPos);
		int flags = Sway.flags(minecraft.level, state.blockPos, block);
		int kind = Sway.kind(flags);
		if (kind == Sway.SWING || kind == Sway.WALL_HANGING) {
			SwayPose.swing(poseStack, state.blockPos, flags, Sway.pivotY(flags));
		} else {
			SwayPose.sign(poseStack, state.blockPos, flags);
		}
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/blockentity/state/SignRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("RETURN"))
	private void vlown$restore(SignRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		poseStack.popPose();
	}
}
