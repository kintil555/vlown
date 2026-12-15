package dev.vlown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vlown.Sway;
import dev.vlown.SwayPose;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BellRenderer;
import net.minecraft.client.renderer.blockentity.state.BellRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The bell body swings in the wind below its bar; the frame is a static block model. */
@Mixin(BellRenderer.class)
abstract class BellRendererMixin {
	@Inject(method = "submit(Lnet/minecraft/client/renderer/blockentity/state/BellRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("HEAD"))
	private void vlown$sway(BellRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		poseStack.pushPose();
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level != null) {
			SwayPose.swing(poseStack, state.blockPos, Sway.bell(), 0.8125F, Sway.BELL_GAIN);
		}
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/blockentity/state/BellRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V", at = @At("RETURN"))
	private void vlown$restore(BellRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		poseStack.popPose();
	}
}
