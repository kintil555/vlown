package dev.vlown;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * Player model of the stickman and of its armor. Vanilla puts the arms 5 pixels from the body while a swing plays,
 * which threw the thin stick arms to the side; here they stay at the shoulder distance of this model. It also gives
 * the figure Alan Becker's relaxed stance: arms a little away from the body and legs a little apart.
 */
public final class StickPlayerModel extends PlayerModel {
	private static final float ARM_SPREAD = 0.14F;
	private static final float LEG_SPREAD = 0.07F;

	private final float shoulder;

	/** shoulder = distance of the arm pivots from the middle of the body. */
	public StickPlayerModel(ModelPart root, float shoulder) {
		super(root, false);
		this.shoulder = shoulder;
	}

	@Override
	public void setupAnim(AvatarRenderState state) {
		super.setupAnim(state);
		if (state.swingAnimation > 0.0F && state.currentSwing != null) {
			float k = shoulder * state.ageScale;
			rightArm.z = Mth.sin(body.yRot) * k;
			rightArm.x = -Mth.cos(body.yRot) * k;
			leftArm.z = -Mth.sin(body.yRot) * k;
			leftArm.x = Mth.cos(body.yRot) * k;
		}
		rightArm.zRot += ARM_SPREAD;
		leftArm.zRot -= ARM_SPREAD;
		rightLeg.zRot += LEG_SPREAD;
		leftLeg.zRot -= LEG_SPREAD;
	}
}
