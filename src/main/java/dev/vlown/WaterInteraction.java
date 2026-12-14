package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.material.FluidState;

/**
 * Tracks swimmers (players, mobs, boats), entry splashes and wake points on the client and writes them into the extended Globals uniform
 * block, where the water shader draws the waves and foam procedurally.
 */
public final class WaterInteraction {
	/** Ripple slots in the Globals block: 0-3 swimmers (xz, heading, intensity), 4-9 splashes, 10-31 trail points. */
	public static final int SLOTS = 32;
	/** Extra vec4 entries appended to the Globals block: one parameter vec4 plus the slots. */
	public static final int UBO_VEC4S = 1 + SLOTS;

	private static final int SWIMMER_SLOTS = 4;
	private static final int SPLASH_FIRST = 4;
	private static final int SPLASH_SLOTS = 6;
	private static final int WAKE_FIRST = 10;
	private static final int WAKE_SLOTS = SLOTS - WAKE_FIRST;
	private static final double SPLASH_LIFE = 1.8;
	private static final double WAKE_LIFE = 3.0;
	private static final double WAKE_SPACING = 0.25;
	private static final double MAX_DISTANCE_SQ = 48.0 * 48.0;
	/** Blocks per tick above which a swimmer throws spray. */
	private static final double SPRAY_SPEED = 0.11;
	private static final double SPRAY_DISTANCE_SQ = 32.0 * 32.0;
	private static final int SPRAY_BUDGET = 48;
	private static final float[] FOAM_WIDTHS = {0.40F, 0.50F, 0.60F, 0.72F};
	private static final long START = System.nanoTime();

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final List<Event> SPLASHES = new ArrayList<>();
	private static final List<Event> WAKES = new ArrayList<>();
	private static final float[] DATA = new float[SLOTS * 4];
	private static ClientLevel lastLevel;
	private static int tickId;
	private static int sprayBudget;

	/** Partial tick of the frame being rendered, set by the Globals mixin before {@link #write}. */
	public static float partialTick;

	private record Event(double x, double z, double birth, float strength) {
	}

	private static final class State {
		boolean init;
		boolean inWater;
		int seen;
		double prevX;
		double prevZ;
		double curX;
		double curZ;
		double lastY;
		double distSq;
		boolean fresh;
		float width = 0.6F;
		double airDy;
		double wakeX;
		double wakeZ;
		float level;
		float speed;
		/** Smoothed unit heading in the xz plane, kept while the swimmer slows down. */
		double hx = 1.0;
		double hz = 0.0;
	}

	private WaterInteraction() {
	}

	private static double now() {
		return (System.nanoTime() - START) / 1.0e9;
	}

	/** Client tick: detects entering the water, and records the wake. */
	public static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		if (level != lastLevel) {
			clear();
			lastLevel = level;
		}
		if (level == null || mc.player == null || !Config.get().interaction) {
			clear();
			return;
		}
		double now = now();
		SPLASHES.removeIf(e -> now - e.birth() > SPLASH_LIFE);
		WAKES.removeIf(e -> now - e.birth() > WAKE_LIFE);

		tickId++;
		sprayBudget = SPRAY_BUDGET;
		for (Entity player : level.entitiesForRendering()) {
			if (!(player instanceof LivingEntity || player instanceof AbstractBoat) || player.isSpectator()
					|| player.isRemoved() || player.isPassenger()) {
				continue;
			}
			double distSq = player.distanceToSqr(mc.player);
			if (distSq > MAX_DISTANCE_SQ) {
				continue;
			}
			State s = STATES.computeIfAbsent(player.getUUID(), k -> {
				State n = new State();
				n.fresh = true;
				return n;
			});
			s.seen = tickId;
			s.distSq = distSq;
			s.width = Math.max(0.4F, player.getBbWidth());
			double x = player.getX();
			double z = player.getZ();
			if (!s.init) {
				s.init = true;
				s.prevX = x;
				s.prevZ = z;
				s.wakeX = x;
				s.wakeZ = z;
				s.lastY = player.getY();
			} else {
				s.prevX = s.curX;
				s.prevZ = s.curZ;
			}
			s.curX = x;
			s.curZ = z;
			double dy = player.getY() - s.lastY;
			s.lastY = player.getY();
			double speed = Math.sqrt((s.curX - s.prevX) * (s.curX - s.prevX) + (s.curZ - s.prevZ) * (s.curZ - s.prevZ));

			double surface = surfaceHeight(level, player);
			boolean inWater = !Double.isNaN(surface) && surface - player.getY() < 1.4;
			if (s.fresh) {
				s.inWater = inWater;
				s.fresh = false;
			}
			if (inWater) {
				if (!s.inWater) {
					float strength = (float) Math.clamp(-s.airDy * 1.6, 0.12, 1.0);
					addEvent(SPLASHES, SPLASH_SLOTS, new Event(x, z, now, strength));
					burst(level, s, x, surface, z, strength);
				}
				if (speed > 0.015) {
					double nx = (s.curX - s.prevX) / speed;
					double nz = (s.curZ - s.prevZ) / speed;
					s.hx += (nx - s.hx) * 0.3;
					s.hz += (nz - s.hz) * 0.3;
					double len = Math.sqrt(s.hx * s.hx + s.hz * s.hz);
					if (len > 1.0e-4) {
						s.hx /= len;
						s.hz /= len;
					}
				}
				if (speed > SPRAY_SPEED && s.distSq < SPRAY_DISTANCE_SQ) {
					spray(level, s, x, surface, z, speed);
				}
				s.speed += (float) (Math.clamp(speed / 0.2, 0.0, 1.0) - s.speed) * 0.35F;
				s.level = Math.min(1.0F, s.level + 0.25F);
				double mx = x - s.wakeX;
				double mz = z - s.wakeZ;
				if (speed > 0.03 && mx * mx + mz * mz >= WAKE_SPACING * WAKE_SPACING) {
					addEvent(WAKES, WAKE_SLOTS, new Event(x, z, now, Math.clamp(s.speed, 0.15F, 1.0F)));
					s.wakeX = x;
					s.wakeZ = z;
				}
			} else {
				s.airDy = dy;
				s.level = Math.max(0.0F, s.level - 0.15F);
				s.wakeX = x;
				s.wakeZ = z;
			}
			s.inWater = inWater;
		}
		STATES.values().removeIf(s -> s.seen != tickId);
	}

	private static void clear() {
		STATES.clear();
		SPLASHES.clear();
		WAKES.clear();
	}

	private static void addEvent(List<Event> list, int max, Event event) {
		list.add(0, event);
		while (list.size() > max) {
			list.remove(list.size() - 1);
		}
	}

	/** Height of the water surface in the column at the player's feet, or NaN when the feet are not in water. */
	private static double surfaceHeight(ClientLevel level, Entity player) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(
				(int) Math.floor(player.getX()), (int) Math.floor(player.getY()), (int) Math.floor(player.getZ()));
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

	/** Water thrown sideways off the hull of a fast swimmer, boat or mob. */
	private static void spray(ClientLevel level, State s, double x, double surface, double z, double speed) {
		Config c = Config.get();
		if (!c.spray || sprayBudget <= 0) {
			return;
		}
		RandomSource random = level.getRandom();
		double excess = speed - SPRAY_SPEED;
		int count = (int) Math.round(Math.clamp((1.0 + excess * 30.0) * c.sprayAmount / 5.0, 1.0, 8.0));
		double px = -s.hz;
		double pz = s.hx;
		double push = Math.min(1.0, speed / 0.3);
		for (int i = 0; i < count && sprayBudget > 0; i++, sprayBudget--) {
			double side = random.nextBoolean() ? 1.0 : -1.0;
			double off = s.width * 0.5 * (0.6 + 0.6 * random.nextDouble());
			double back = random.nextDouble() * s.width * 0.4;
			double lateral = side * (0.04 + 0.10 * random.nextDouble() * push);
			level.addParticle(ParticleTypes.SPLASH,
					x + px * side * off - s.hx * back, surface + 0.02, z + pz * side * off - s.hz * back,
					px * lateral + s.hx * speed * 0.6, 0.0, pz * lateral + s.hz * speed * 0.6);
		}
	}

	/** Ring of droplets when something lands in the water. */
	private static void burst(ClientLevel level, State s, double x, double surface, double z, float strength) {
		Config c = Config.get();
		if (!c.spray || s.distSq > SPRAY_DISTANCE_SQ) {
			return;
		}
		RandomSource random = level.getRandom();
		int count = (int) Math.round((4 + strength * 22) * c.sprayAmount / 5.0);
		for (int i = 0; i < count && sprayBudget > 0; i++, sprayBudget--) {
			double a = random.nextDouble() * Math.PI * 2.0;
			double r = s.width * 0.3 * random.nextDouble();
			double v = (0.03 + 0.10 * random.nextDouble()) * (0.5 + strength);
			level.addParticle(ParticleTypes.SPLASH, x + Math.cos(a) * r, surface + 0.02, z + Math.sin(a) * r,
					Math.cos(a) * v, 0.0, Math.sin(a) * v);
		}
	}

	/** Positions are wrapped to 1024 blocks, like the world positions in the terrain vertex shaders. */
	private static float wrap(double v) {
		return (float) (((v % 1024.0) + 1024.0) % 1024.0);
	}

	/** Appends the Vlown part of the Globals block. Always writes the full size so the layout never changes. */
	public static void write(Std140Builder builder) {
		Config c = Config.get();
		double now = now();
		builder.putVec4(Math.max(1, c.ditherSize), FOAM_WIDTHS[Math.clamp(c.foamWidth, 0, 3)],
				(float) (now % 4096.0), 0.0F);
		Arrays.fill(DATA, 0.0F);
		if (c.interaction && lastLevel != null) {
			fill(now);
		}
		for (int i = 0; i < SLOTS; i++) {
			builder.putVec4(DATA[i * 4], DATA[i * 4 + 1], DATA[i * 4 + 2], DATA[i * 4 + 3]);
		}
	}

	private static void fill(double now) {
		List<State> active = new ArrayList<>();
		for (State s : STATES.values()) {
			if (s.level > 0.01F) {
				active.add(s);
			}
		}
		active.sort((a, b) -> Double.compare(a.distSq, b.distSq));
		int slot = 0;
		for (int i = 0; i < active.size() && slot < SWIMMER_SLOTS; i++) {
			slot = putSwimmer(slot, active.get(i));
		}
		for (int i = 0; i < SPLASHES.size() && i < SPLASH_SLOTS; i++) {
			put(SPLASH_FIRST + i, SPLASHES.get(i), now);
		}
		for (int i = 0; i < WAKES.size() && i < WAKE_SLOTS; i++) {
			put(WAKE_FIRST + i, WAKES.get(i), now);
		}
	}

	private static int putSwimmer(int slot, State s) {
		double x = s.prevX + (s.curX - s.prevX) * partialTick;
		double z = s.prevZ + (s.curZ - s.prevZ) * partialTick;
		DATA[slot * 4] = wrap(x);
		DATA[slot * 4 + 1] = wrap(z);
		// z = heading angle of the swimmer, w = intensity: a faint disturbance at rest, full when swimming fast.
		DATA[slot * 4 + 2] = (float) Math.atan2(s.hz, s.hx);
		DATA[slot * 4 + 3] = Math.max(0.02F, s.level * (0.12F + 0.88F * s.speed));
		return slot + 1;
	}

	private static void put(int slot, Event e, double now) {
		DATA[slot * 4] = wrap(e.x());
		DATA[slot * 4 + 1] = wrap(e.z());
		DATA[slot * 4 + 2] = (float) (now - e.birth());
		DATA[slot * 4 + 3] = e.strength();
	}
}
