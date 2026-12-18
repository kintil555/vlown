package dev.vlown.mixin;

import dev.vlown.Config;
import dev.vlown.FallingLeaves;
import dev.vlown.LeafCling;
import dev.vlown.Sway;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.FallingParticle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Vanilla falling leaves (cherry, pale oak, tinted leaves) drift downwind with the same wind field as the sway
 * shader, and can cling to the player.
 */
@Mixin(FallingParticle.class)
abstract class FallingParticleMixin extends SingleQuadParticle implements LeafCling {
	/** Blocks per second of drift at wind offset 1. */
	@Unique
	private static final double VLOWN$WIND_SPEED = 9.0;

	@Unique
	private Vec3 vlown$offset;
	@Unique
	private boolean vlown$head;
	@Unique
	private int vlown$held;
	@Unique
	private int vlown$hold;

	protected FallingParticleMixin(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
		super(level, x, y, z, sprite);
	}

	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void vlown$tick(CallbackInfo ci) {
		Config config = Config.get();
		if (this.vlown$offset != null) {
			ci.cancel();
			LocalPlayer player = Minecraft.getInstance().player;
			if (player == null || player.level() != this.level || !config.leavesOnPlayer || !config.fallingLeaves) {
				this.remove();
				return;
			}
			if (++this.vlown$held > this.vlown$hold) {
				this.vlown$release(0.3);
				return;
			}
			this.xo = this.x;
			this.yo = this.y;
			this.zo = this.z;
			this.oRoll = this.roll;
			// The model is not standing (swimming, gliding, sleeping, crawling): the spot is wrong, so the leaf drops.
			if (player.isSwimming() || player.isFallFlying() || player.isSleeping() || player.isVisuallyCrawling()) {
				this.vlown$release(0.3);
				return;
			}
			Vec3 at = FallingLeaves.worldPosition(player, this.vlown$offset, this.vlown$head);
			this.setPos(at.x, at.y, at.z);
			return;
		}
		if (config.fallingLeaves) {
			float seconds = this.level.getGameTime() % 24000L / 20.0F;
			float[] wind = Sway.windAt(this.x, this.z, seconds);
			// Pull the speed towards the wind; the vanilla swirl is added on top of it.
			this.xd += (wind[0] * VLOWN$WIND_SPEED / 20.0 - this.xd) * 0.05;
			this.zd += (wind[1] * VLOWN$WIND_SPEED / 20.0 - this.zd) * 0.05;
		}
	}

	@Override
	public void vlown$attach(Vec3 offset, boolean head, int holdTicks) {
		this.vlown$offset = offset;
		this.vlown$head = head;
		this.vlown$hold = holdTicks;
		this.vlown$held = 0;
	}

	@Override
	public boolean vlown$attached() {
		return this.vlown$offset != null;
	}

	@Override
	public void vlown$release(double burst) {
		if (this.vlown$offset == null) {
			return;
		}
		this.vlown$offset = null;
		double angle = this.random.nextDouble() * Math.PI * 2.0;
		this.xd = Math.cos(angle) * burst / 20.0;
		this.zd = Math.sin(angle) * burst / 20.0;
		this.yd = (0.4 + this.random.nextDouble() * 0.6) / 20.0;
	}
}
