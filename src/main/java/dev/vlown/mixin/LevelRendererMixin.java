package dev.vlown.mixin;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import dev.vlown.Clouds;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Hands the light direction and the camera's cloud cell to the cloud shader. */
@Mixin(LevelRenderer.class)
abstract class LevelRendererMixin {
	@Shadow
	@Final
	private LevelRenderState levelRenderState;

	@Inject(method = "addCloudsPass", at = @At("HEAD"))
	private void vlown$cloudState(FrameGraphBuilder frame, GpuBufferSlice fogBuffer, CallbackInfo ci) {
		LevelRenderState state = levelRenderState;
		Clouds.capture(state.skyRenderState.sunAngle, state.skyRenderState.moonAngle, state.gameTime,
				state.worldPartialTicks, state.cameraRenderState.pos);
	}
}
