package dev.vlown;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;

/** Client side water interaction: entry waves, a foam collar around swimmers and a widening wake. */
public final class WaterInteraction {
	private static final double MAX_DISTANCE_SQ = 48.0 * 48.0;
	private static final float LIFT = 0.02F;
	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final List<Delayed> DELAYED = new ArrayList<>();
	private static ClientLevel lastLevel;

	private static final class State {
		boolean init;
		boolean inWater;
		double lastX;
		double lastY;
		double lastZ;
		double airDy;
	}

	private static final class Delayed {
		final double x;
		final double y;
		final double z;
		final float reach;
		int delay;

		Delayed(double x, double y, double z, float reach, int delay) {
			this.x = x;
			this.y = y;
			this.z = z;
			this.reach = reach;
			this.delay = delay;
		}
	}

	private WaterInteraction() {
	}

	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level != lastLevel) {
			STATES.clear();
			DELAYED.clear();
			lastLevel = level;
		}
		if (level == null || mc.player == null || mc.isPaused() || !Config.get().interaction) {
			return;
		}
		var atlas = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES);
		TextureAtlasSprite ring = atlas.getSprite(VlownClient.id("ripple"));
		TextureAtlasSprite puff = atlas.getSprite(VlownClient.id("foam"));
		RandomSource random = level.getRandom();

		for (Iterator<Delayed> it = DELAYED.iterator(); it.hasNext();) {
			Delayed d = it.next();
			if (--d.delay <= 0) {
				ring(mc, ring, d.x, d.y, d.z, d.reach);
				it.remove();
			}
		}

		long time = level.getGameTime();
		for (Player player : level.players()) {
			if (player.isSpectator() || player.distanceToSqr(mc.player) > MAX_DISTANCE_SQ) {
				STATES.remove(player.getUUID());
				continue;
			}
			State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
			double dx = s.init ? player.getX() - s.lastX : 0.0;
			double dy = s.init ? player.getY() - s.lastY : 0.0;
			double dz = s.init ? player.getZ() - s.lastZ : 0.0;
			s.lastX = player.getX();
			s.lastY = player.getY();
			s.lastZ = player.getZ();
			s.init = true;

			double surface = surfaceHeight(level, player);
			boolean inWater = !Double.isNaN(surface) && surface - player.getY() < 1.4;
			if (inWater) {
				double y = surface + LIFT;
				if (!s.inWater) {
					splash(mc, ring, puff, random, player, y, (float) Mth.clamp(-s.airDy, 0.0, 1.0));
				}
				collar(mc, puff, random, player, y, time);
				double speed = Math.sqrt(dx * dx + dz * dz);
				if (speed > 0.03) {
					wake(mc, puff, player, y, dx / speed, dz / speed, speed, time);
				} else if (time % 24 == 0) {
					ring(mc, ring, player.getX(), y, player.getZ(), 0.9F);
				}
			} else {
				s.airDy = dy;
			}
			s.inWater = inWater;
		}
	}

	/** Height of the water surface in the column at the player's feet, or NaN when the feet are not in water. */
	private static double surfaceHeight(ClientLevel level, Player player) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(
				Mth.floor(player.getX()), Mth.floor(player.getY()), Mth.floor(player.getZ()));
		if (!level.getFluidState(pos).is(FluidTags.WATER)) {
			return Double.NaN;
		}
		for (int i = 0; i < 12; i++) {
			pos.move(Direction.UP);
			if (!level.getFluidState(pos).is(FluidTags.WATER)) {
				pos.move(Direction.DOWN);
				break;
			}
		}
		FluidState fluid = level.getFluidState(pos);
		return pos.getY() + fluid.getHeight(level, pos);
	}

	/** Waves on entering the water: stronger and wider the faster the fall, plus foam thrown outward. */
	private static void splash(Minecraft mc, TextureAtlasSprite ring, TextureAtlasSprite puff, RandomSource random,
			Player player, double y, float strength) {
		double x = player.getX();
		double z = player.getZ();
		float reach = 1.3F + strength * 2.2F;
		ring(mc, ring, x, y, z, reach);
		if (strength > 0.15F) {
			DELAYED.add(new Delayed(x, y, z, reach * 0.8F, 5));
			DELAYED.add(new Delayed(x, y, z, reach * 0.6F, 10));
		}
		int count = 6 + (int) (strength * 10.0F);
		for (int i = 0; i < count; i++) {
			double angle = Math.PI * 2.0 * i / count + random.nextDouble() * 0.4;
			double speed = 0.03 + random.nextDouble() * 0.05 * (0.5 + strength);
			double cos = Math.cos(angle);
			double sin = Math.sin(angle);
			float size = 0.10F + random.nextFloat() * 0.06F;
			mc.particleEngine.add(new WaterFoamParticle(mc.level, x + cos * 0.3, y, z + sin * 0.3, puff,
					size, size * 1.5F, 14 + random.nextInt(10), 0.9F, cos * speed, sin * speed, 0.9F));
		}
	}

	/** Small foam dots drifting away from the swimmer's body. */
	private static void collar(Minecraft mc, TextureAtlasSprite puff, RandomSource random, Player player, double y,
			long time) {
		if (time % 3 != 0) {
			return;
		}
		double radius = player.getBbWidth() * 0.5 + 0.08;
		for (int i = 0; i < 2; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double r = radius + random.nextDouble() * 0.2;
			double cos = Math.cos(angle);
			double sin = Math.sin(angle);
			float size = 0.07F + random.nextFloat() * 0.04F;
			mc.particleEngine.add(new WaterFoamParticle(mc.level, player.getX() + cos * r, y, player.getZ() + sin * r,
					puff, size, size * 1.4F, 12 + random.nextInt(8), 0.8F, cos * 0.008, sin * 0.008, 0.95F));
		}
	}

	/** Foam left behind a moving swimmer. Side puffs drift outward and slow down, so the trail widens gently. */
	private static void wake(Minecraft mc, TextureAtlasSprite puff, Player player, double y, double nx, double nz,
			double speed, long time) {
		if (speed <= 0.15 && time % 2 != 0) {
			return;
		}
		double bx = player.getX() - nx * player.getBbWidth() * 0.5;
		double bz = player.getZ() - nz * player.getBbWidth() * 0.5;
		double px = -nz;
		double pz = nx;
		mc.particleEngine.add(new WaterFoamParticle(mc.level, bx, y, bz, puff, 0.14F, 0.22F, 26, 0.75F, 0.0, 0.0, 1.0F));
		for (int side = -1; side <= 1; side += 2) {
			mc.particleEngine.add(new WaterFoamParticle(mc.level, bx + px * 0.16 * side, y, bz + pz * 0.16 * side, puff,
					0.10F, 0.18F, 28, 0.7F, px * 0.016 * side, pz * 0.016 * side, 0.92F));
		}
	}

	private static void ring(Minecraft mc, TextureAtlasSprite ring, double x, double y, double z, float reach) {
		mc.particleEngine.add(new WaterFoamParticle(mc.level, x, y, z, ring, Math.min(0.3F, reach * 0.3F), reach, 22,
				0.85F, 0.0, 0.0, 1.0F));
	}
}
