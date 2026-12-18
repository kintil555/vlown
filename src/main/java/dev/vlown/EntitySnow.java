package dev.vlown;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.animal.polarbear.PolarBear;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.entity.monster.zombie.Frostbite;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Snow on living entities. The feet pick up snow while the entity walks on snow and lose it again some seconds after
 * it has left the snow; the body gets a thin dusting in a snowstorm and in powder snow. The amounts are sent to the
 * entity shader in the model tint, which the shader decodes in entity.vsh:
 * alpha = 192 + stickman flag (32) + lagged head pitch (0..30, 31 = none), red and green = height of the ground
 * relative to the camera (14 bits, 1/128 block, 64 blocks either way), blue = feet and body in sixteen steps each.
 * The head pitch lags behind the real one at a fixed speed, so snow settles on a face that looks up one texel at a
 * time and melts off one texel at a time when the head tilts down again.
 */
public final class EntitySnow {
	private static final Map<Integer, Track> TRACKS = new HashMap<>();
	private static final float FEET_RISE = 0.9F;
	private static final float FEET_FADE = 0.2F;
	private static final float BODY_RISE_STORM = 0.15F;
	private static final float BODY_RISE_POWDER = 2.0F;
	private static final float BODY_FADE = 0.1F;
	/** Degrees per second the snow follows the head pitch. */
	private static final float PITCH_RATE = 28.0F;
	private static final int NO_LAG = 31;
	private static ClientLevel lastLevel;

	private EntitySnow() {
	}

	private static final class Track {
		float feet;
		float body;
		float pitch;
		boolean pitchSet;
		long last;
	}

	/** Mobs that are made of frost or live in it carry no extra snow: their own textures already are frozen. */
	private static boolean isFrostMob(LivingEntity entity) {
		return entity instanceof Frostbite || entity instanceof Stray || entity instanceof PolarBear
				|| entity instanceof SnowGolem;
	}

	/**
	 * The tint for this entity this frame, or -1 when it carries nothing. stick marks the stickman model, avatar
	 * entities with an upright body get the lagged head pitch.
	 */
	public static int tint(LivingEntity entity, double cameraY, float partialTick, boolean stick, boolean avatar,
			float headPitch, boolean upright) {
		if (!(entity.level() instanceof ClientLevel level)) {
			return -1;
		}
		float feetAmount = 0.0F;
		float bodyAmount = 0.0F;
		int lag = NO_LAG;
		if (Config.get().entitySnow && !isFrostMob(entity)) {
			if (level != lastLevel) {
				lastLevel = level;
				TRACKS.clear();
			}
			long now = System.nanoTime();
			Track track = TRACKS.computeIfAbsent(entity.getId(), id -> {
				Track t = new Track();
				t.last = now;
				return t;
			});
			float dt = Math.clamp((now - track.last) / 1.0e9F, 0.0F, 0.1F);
			track.last = now;
			updateAmounts(entity, level, track, dt);
			if (avatar && upright) {
				if (!track.pitchSet) {
					track.pitch = headPitch;
					track.pitchSet = true;
				}
				float step = PITCH_RATE * dt;
				track.pitch += Math.clamp(headPitch - track.pitch, -step, step);
				lag = Math.round((Math.clamp(track.pitch, -90.0F, 90.0F) + 90.0F) / 180.0F * 30.0F);
			} else {
				track.pitchSet = false;
			}
			if (TRACKS.size() > 256) {
				Iterator<Track> it = TRACKS.values().iterator();
				while (it.hasNext()) {
					if (now - it.next().last > 10_000_000_000L) {
						it.remove();
					}
				}
			}
			feetAmount = track.feet;
			bodyAmount = track.body;
		}
		int feet = Math.round(feetAmount * 15.0F);
		int body = Math.round(bodyAmount * 15.0F);
		if (feet == 0 && body == 0 && !stick) {
			return -1;
		}
		if (stick && lag == NO_LAG) {
			lag = 15;
		}
		double relY = Mth.lerp(partialTick, entity.yOld, entity.getY()) - cameraY;
		int u = Math.clamp((int) Math.round((relY + 64.0) * 128.0), 0, 16383);
		int alpha = 192 + (stick ? 32 : 0) + lag;
		return alpha << 24 | (u >> 8) << 16 | (u & 255) << 8 | feet << 4 | body;
	}

	/** Grows and melts the snow on the feet and the body. */
	private static void updateAmounts(LivingEntity entity, ClientLevel level, Track track, float dt) {
		BlockPos feetPos = entity.blockPosition();
		BlockState atFeet = level.getBlockState(feetPos);
		BlockState below = level.getBlockState(feetPos.below());
		boolean inPowder = atFeet.is(Blocks.POWDER_SNOW)
				|| level.getBlockState(BlockPos.containing(entity.getEyePosition())).is(Blocks.POWDER_SNOW)
				|| entity.getTicksFrozen() > 0;
		boolean onSnow = inPowder || atFeet.is(Blocks.SNOW) || (entity.onGround()
				&& (below.is(Blocks.SNOW_BLOCK) || below.is(Blocks.POWDER_SNOW)));
		double dx = entity.getX() - entity.xo;
		double dz = entity.getZ() - entity.zo;
		boolean moving = dx * dx + dz * dz > 2.5e-5;

		if (entity.isInWater()) {
			track.feet -= dt;
		} else if (inPowder) {
			track.feet += dt * BODY_RISE_POWDER;
		} else if (onSnow) {
			if (moving) {
				track.feet += dt * FEET_RISE;
			}
		} else {
			track.feet -= dt * FEET_FADE;
		}

		boolean storm = level.isRaining() && level.canSeeSky(BlockPos.containing(entity.getEyePosition()))
				&& level.getBiome(feetPos).value().getPrecipitationAt(feetPos, level.getSeaLevel()) == Biome.Precipitation.SNOW;
		if (inPowder) {
			track.body += dt * BODY_RISE_POWDER;
		} else if (storm && !entity.isInWater()) {
			track.body += dt * BODY_RISE_STORM;
		} else {
			track.body -= dt * (entity.isInWater() ? 1.0F : BODY_FADE);
		}
		track.feet = Math.clamp(track.feet, 0.0F, 1.0F);
		track.body = Math.clamp(track.body, 0.0F, 1.0F);
	}
}
