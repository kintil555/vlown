package dev.vlown.mixin;

import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.buffers.Std140SizeCalculator;
import dev.vlown.GroundFog;
import dev.vlown.WaterInteraction;
import java.nio.ByteBuffer;
import net.minecraft.client.renderer.GlobalSettingsUniform;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Appends the Vlown water, cloud and ground fog data to the Globals block. The block in globals.glsl is extended to match. */
@Mixin(GlobalSettingsUniform.class)
abstract class GlobalSettingsUniformMixin {
	@Redirect(method = "<clinit>", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/buffers/Std140SizeCalculator;get()I"))
	private static int vlown$size(Std140SizeCalculator calculator) {
		for (int i = 0; i < WaterInteraction.UBO_VEC4S; i++) {
			calculator.putVec4();
		}
		return calculator.get();
	}

	@Inject(method = "update", at = @At("HEAD"))
	private void vlown$partial(int width, int height, double glintAlpha, long gameTime, float worldPartialTicks,
			int menuBlurRadius, Vec3 cameraPos, boolean useRgss, CallbackInfo ci) {
		WaterInteraction.partialTick = worldPartialTicks;
		GroundFog.camera(cameraPos, worldPartialTicks);
	}

	@Redirect(method = "update", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/buffers/Std140Builder;get()Ljava/nio/ByteBuffer;"))
	private ByteBuffer vlown$write(Std140Builder builder) {
		WaterInteraction.write(builder);
		return builder.get();
	}
}
