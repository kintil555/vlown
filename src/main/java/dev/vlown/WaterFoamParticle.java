package dev.vlown;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** A flat quad lying on the water surface that grows, drifts and fades. Used for ripples, foam puffs and wake. */
final class WaterFoamParticle extends SingleQuadParticle {
	private static final Quaternionf FLAT = new Quaternionf().rotateX(-(float) (Math.PI / 2.0));

	private final float startSize;
	private final float endSize;
	private final float maxAlpha;

	WaterFoamParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, float startSize,
			float endSize, int lifetime, float maxAlpha, double xd, double zd, float drag) {
		super(level, x, y, z, sprite);
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.friction = drag;
		this.lifetime = lifetime;
		this.startSize = startSize;
		this.endSize = endSize;
		this.maxAlpha = maxAlpha;
		this.quadSize = startSize;
		this.xd = xd;
		this.yd = 0.0;
		this.zd = zd;
		this.alpha = maxAlpha;
		setColor(0.93F, 0.97F, 0.98F);
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		if (this.age++ >= this.lifetime) {
			remove();
			return;
		}
		setPos(this.x + this.xd, this.y, this.z + this.zd);
		this.xd *= this.friction;
		this.zd *= this.friction;
	}

	@Override
	public float getQuadSize(float partialTick) {
		float t = Mth.clamp((this.age + partialTick) / this.lifetime, 0.0F, 1.0F);
		// Fast at first, then slows down like a spreading wave.
		float eased = 1.0F - (1.0F - t) * (1.0F - t);
		float fade = t < 0.25F ? t / 0.25F : 1.0F - (t - 0.25F) / 0.75F;
		this.alpha = this.maxAlpha * Mth.clamp(fade, 0.0F, 1.0F);
		return Mth.lerp(eased, this.startSize, this.endSize);
	}

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		// Alpha is updated in getQuadSize, which extractRotatedQuad calls after reading the color, so refresh it first.
		getQuadSize(partialTick);
		extractRotatedQuad(state, camera, FLAT, partialTick);
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
