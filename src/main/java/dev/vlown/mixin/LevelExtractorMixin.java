package dev.vlown.mixin;

import dev.vlown.FallingLeaves;
import dev.vlown.WindGusts;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
	@Inject(method = "extractGizmos", at = @At("HEAD"))
	private void vlown$windGusts(CallbackInfo ci) {
		WindGusts.submit((LevelExtractor) (Object) this);
		FallingLeaves.submit((LevelExtractor) (Object) this);
	}
}
