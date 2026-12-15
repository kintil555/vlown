package dev.vlown.mixin;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.resource.GraphicsResourceAllocator;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.llamalad7.mixinextras.sugar.Local;
import dev.vlown.Clouds;
import dev.vlown.Config;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.ShaderManager;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the light direction and the camera's cloud cell to the cloud shader, and adds the rim light post effect. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	private static final Identifier RIM_CHAIN = Identifier.fromNamespaceAndPath("vlown", "rim");

	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Shadow
	@Final
	private ShaderManager shaderManager;

	@Shadow
	@Final
	private LevelTargetBundle targets;

	@Shadow
	@Final
	private GameRenderer gameRenderer;

	@Inject(method = "addCloudsPass", at = @At("HEAD"))
	private void vlown$cloudState(FrameGraphBuilder frame, GpuBufferSlice fogBuffer, CallbackInfo ci) {
		LevelRenderState state = levelRenderState;
		Clouds.capture(state.skyRenderState.sunAngle, state.skyRenderState.moonAngle, state.gameTime,
				state.worldPartialTicks, state.cameraRenderState.pos);
	}

	/** The rim light reads the depth of the finished world, so it joins the frame right after the main pass. */
	@Inject(method = "render", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/LevelRenderer;addMainPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;"
					+ "Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;"
					+ "Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"
					+ "Lnet/minecraft/client/renderer/chunk/ChunkSectionsToRender;Z)V",
			shift = At.Shift.AFTER))
	private void vlown$rim(GraphicsResourceAllocator resourceAllocator, boolean renderOutline, CameraRenderState cameraState,
			GpuBufferSlice fogBuffer, boolean consistentDepthRequired, CallbackInfo ci, @Local FrameGraphBuilder frame) {
		if (!Config.get().rim) {
			return;
		}
		PostChain chain = shaderManager.getPostChain(RIM_CHAIN, LevelTargetBundle.MAIN_TARGETS);
		if (chain != null) {
			chain.addToFrame(frame, gameRenderer.mainRenderTarget().width, gameRenderer.mainRenderTarget().height, targets);
		}
	}
}
