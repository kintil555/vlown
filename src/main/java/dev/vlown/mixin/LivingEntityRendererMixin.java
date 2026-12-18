package dev.vlown.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.vlown.Config;
import dev.vlown.EntitySnow;
import dev.vlown.SnowCarrier;
import dev.vlown.Stickman;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Works out the snow on a living entity when its render state is filled and sends it to the shader in the model tint.
 * Players also get the stickman model for the duration of their submit call.
 */
@Mixin(LivingEntityRenderer.class)
abstract class LivingEntityRendererMixin {
	private static final String SUBMIT = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;"
			+ "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;"
			+ "Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V";

	@Shadow
	protected EntityModel model;

	@Unique
	private EntityModel vlown$vanillaModel;

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;"
			+ "Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V", at = @At("TAIL"))
	private void vlown$extractSnow(LivingEntity entity, LivingEntityRenderState state, float partialTicks, CallbackInfo ci) {
		var camera = Minecraft.getInstance().getEntityRenderDispatcher().camera;
		boolean avatar = entity instanceof Avatar;
		boolean stick = avatar && Config.get().stickman;
		boolean upright = (state.pose == Pose.STANDING || state.pose == Pose.CROUCHING) && !state.isUpsideDown
				&& !state.isAutoSpinAttack;
		int tint = camera == null ? -1
				: EntitySnow.tint(entity, camera.position().y(), partialTicks, stick, avatar, state.xRot, upright);
		SnowCarrier carrier = (SnowCarrier) (Object) state;
		carrier.vlown$setSnow(tint);
		carrier.vlown$setStick(stick && camera != null);
	}

	@Shadow
	public abstract Identifier getTextureLocation(LivingEntityRenderState state);

	/** The stickman is drawn opaque: its key colour must reach the screen unblended for the pixel pass. */
	@Inject(method = "getRenderType", at = @At("RETURN"), cancellable = true)
	private void vlown$stickOpaque(LivingEntityRenderState state, boolean visible, boolean forceTransparent, boolean glowing,
			CallbackInfoReturnable<RenderType> cir) {
		if (visible && !forceTransparent && cir.getReturnValue() != null && ((SnowCarrier) (Object) state).vlown$isStick()
				&& (Object) this instanceof AvatarRenderer<?>) {
			cir.setReturnValue(RenderTypes.entityCutout(getTextureLocation(state)));
		}
	}

	@Inject(method = "getModelTint", at = @At("RETURN"), cancellable = true)
	private void vlown$snowTint(LivingEntityRenderState state, CallbackInfoReturnable<Integer> cir) {
		int tint = ((SnowCarrier) (Object) state).vlown$getSnow();
		if (tint != -1 && cir.getReturnValueI() == -1) {
			cir.setReturnValue(tint);
		}
	}

	@Inject(method = SUBMIT, at = @At("HEAD"))
	private void vlown$stickmanIn(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		if (((SnowCarrier) (Object) state).vlown$isStick() && (Object) this instanceof AvatarRenderer<?>) {
			vlown$vanillaModel = model;
			// The limbs on the side away from the camera are the far (darker) ones.
			double yaw = Math.toRadians(state.bodyRot);
			boolean leftFar = (camera.pos.x() - state.x) * Math.cos(yaw) + (camera.pos.z() - state.z) * Math.sin(yaw) < 0.0;
			model = Stickman.model(leftFar);
		}
	}

	@Inject(method = SUBMIT, at = @At("TAIL"))
	private void vlown$stickmanOut(LivingEntityRenderState state, PoseStack poseStack, SubmitNodeCollector collector,
			CameraRenderState camera, CallbackInfo ci) {
		if (vlown$vanillaModel != null) {
			model = vlown$vanillaModel;
			vlown$vanillaModel = null;
		}
	}
}
