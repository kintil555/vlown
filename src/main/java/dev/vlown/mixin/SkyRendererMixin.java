package dev.vlown.mixin;

import dev.vlown.BiomeAtmosphere;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType.Skybox;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Pulls the sky colour towards the colour of the biome. */
@Mixin(SkyRenderer.class)
abstract class SkyRendererMixin {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void vlown$biomeSky(ClientLevel level, float partialTicks, Camera camera, SkyRenderState state,
			CallbackInfo ci) {
		if (state.skybox == Skybox.OVERWORLD) {
			BiomeAtmosphere.applySky(state, partialTicks);
		}
	}
}
