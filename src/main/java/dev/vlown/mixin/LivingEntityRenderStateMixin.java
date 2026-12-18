package dev.vlown.mixin;

import dev.vlown.SnowCarrier;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(LivingEntityRenderState.class)
abstract class LivingEntityRenderStateMixin implements SnowCarrier {
	private int vlown$snow = -1;
	private boolean vlown$stick;

	@Override
	public int vlown$getSnow() {
		return vlown$snow;
	}

	@Override
	public void vlown$setSnow(int tint) {
		vlown$snow = tint;
	}

	@Override
	public boolean vlown$isStick() {
		return vlown$stick;
	}

	@Override
	public void vlown$setStick(boolean stick) {
		vlown$stick = stick;
	}
}
