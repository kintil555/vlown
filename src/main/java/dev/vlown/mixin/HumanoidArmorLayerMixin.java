package dev.vlown.mixin;

import dev.vlown.SnowCarrier;
import dev.vlown.Stickman;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.EquipmentSlot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Armor on the stickman uses armor models fitted to the stick limbs, not the vanilla boxes. */
@Mixin(HumanoidArmorLayer.class)
abstract class HumanoidArmorLayerMixin {
	@Inject(method = "getArmorModel", at = @At("RETURN"), cancellable = true)
	private void vlown$stickArmor(HumanoidRenderState state, EquipmentSlot slot, CallbackInfoReturnable<HumanoidModel<?>> cir) {
		if (!state.isBaby && ((SnowCarrier) (Object) state).vlown$isStick()) {
			cir.setReturnValue(Stickman.armor(slot));
		}
	}
}
