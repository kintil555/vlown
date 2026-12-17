package dev.vlown.mixin;

import dev.vlown.EntitySnow;
import dev.vlown.SnowCarrier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Works out the snow on a living entity when its render state is filled and sends it to the shader in the model tint. */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
			+ "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
	private void vlown$extractSnow(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		var camera = Minecraft.getInstance().getEntityRenderDispatcher().camera;
		int tint = camera == null ? -1 : EntitySnow.tint(entity, camera.position().y(), partialTicks);
		((SnowCarrier) (Object) state).vlown$setSnow(tint);
	}

	@Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
	private void vlown$snowTint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		int tint = ((SnowCarrier) (Object) state).vlown$getSnow();
		if (tint != -1 && cir.getReturnValueI() == -1) {
			cir.setReturnValue(tint);
		}
	}
}
