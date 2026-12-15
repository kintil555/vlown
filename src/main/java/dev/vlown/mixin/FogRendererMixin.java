package dev.vlown.mixin;

import dev.vlown.BiomeAtmosphere;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gives the fog the colour of the biome, and brings the haze of hazy biomes closer. Only in the open air. */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
	@Inject(method = "setupFog", at = @At("RETURN"))
	private void vlown$biomeFog(Camera camera, int renderDistanceInChunks, DeltaTracker deltaTracker,
			float darkenWorldAmount, ClientLevel level, boolean shouldCreateBossFog, CallbackInfoReturnable<FogData> cir) {
		if (level.dimension() == Level.OVERWORLD && camera.getFogType() == FogType.NONE) {
			BiomeAtmosphere.applyFog(cir.getReturnValue(), deltaTracker.getGameTimeDeltaPartialTick(false));
		}
	}
}
