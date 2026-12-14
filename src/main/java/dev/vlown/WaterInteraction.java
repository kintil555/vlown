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
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;

/**
 * Tracks entry splashes and wake emitters on the client and writes them into the extended Globals uniform block.
 * Emitters stay where they were dropped: the water shader turns each one into a ring wave that spreads out and fades,
 * and the rings add up to a V behind a moving swimmer, so nothing follows the player's rotation.
 */
public final class WaterInteraction {
	/** Slots in the Globals block: 0-5 entry splashes, 6-63 wake emitters. */
	public static final int SLOTS = 64;
	/** Extra vec4 entries appended to the Globals block: one parameter vec4 plus the slots. */
	public static final int UBO_VEC4S = 1 + SLOTS;

	private static final int SPLASH_FIRST = 0;
	private static final int SPLASH_SLOTS = 6;
	private static final int WAKE_FIRST = 6;
	private static final int WAKE_SLOTS = SLOTS - WAKE_FIRST;
	private static final double SPLASH_LIFE = 1.8;
	private static final double WAKE_LIFE = 3.2;
	private static final double WAKE_SPACING = 0.22;
	/** Water depth at the feet below which nothing happens: wet toes do not make waves. */
	private static final double MIN_DEPTH = 0.3;
	private static final double MAX_DISTANCE_SQ = 48.0 * 48.0;
	private static final float[] FOAM_WIDTHS = {0.40F, 0.50F, 0.60F, 0.72F};
	private static final long START = System.nanoTime();

	private static final Map<UUID, State> STATES = new HashMap<>();
	private static final List<Event> SPLASHES = new ArrayList<>();
	private static final List<Event> WAKES = new ArrayList<>();
	private static final float[] DATA = new float[SLOTS * 4];
	private static ClientLevel lastLevel;
	private static int tickId;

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
		double lastY;
		double airDy;
		double wakeX;
		double wakeZ;
		float speed;
	}

	private WaterInteraction() {
	}

	private static double now() {
		return (System.nanoTime() - START) / 1.0e9;
	}

	/** Client tick: detects entering the water, and drops wake emitters while someone moves through it. */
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
		for (Player player : level.players()) {
			if (player.isSpectator() || player.distanceToSqr(mc.player) > MAX_DISTANCE_SQ) {
				continue;
			}
			State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
			s.seen = tickId;
			double x = player.getX();
			double z = player.getZ();
			if (!s.init) {
				s.init = true;
				s.prevX = x;
				s.prevZ = z;
				s.wakeX = x;
				s.wakeZ = z;
				s.lastY = player.getY();
			}
			double dy = player.getY() - s.lastY;
			s.lastY = player.getY();
			double speed = Math.sqrt((x - s.prevX) * (x - s.prevX) + (z - s.prevZ) * (z - s.prevZ));
			s.prevX = x;
			s.prevZ = z;
			s.speed += (float) (Math.clamp(speed / 0.2, 0.0, 1.0) - s.speed) * 0.35F;

			double surface = surfaceHeight(level, player);
			double depth = Double.isNaN(surface) ? 0.0 : surface - player.getY();
			boolean inWater = depth > MIN_DEPTH;
			if (inWater) {
				if (!s.inWater) {
					float strength = (float) Math.clamp(-s.airDy * 1.6, 0.12, 1.0);
					addEvent(SPLASHES, SPLASH_SLOTS, new Event(x, z, now, strength));
				}
				// Waist-deep or swimming gives a full wake, wading in shallow water only a small one.
				float submerged = player.isSwimming() ? 1.0F : (float) Math.clamp((depth - MIN_DEPTH) / 0.7, 0.0, 1.0);
				double mx = x - s.wakeX;
				double mz = z - s.wakeZ;
				if (speed > 0.03 && mx * mx + mz * mz >= WAKE_SPACING * WAKE_SPACING) {
					float strength = Math.clamp(s.speed * submerged, 0.0F, 1.0F);
					if (strength > 0.08F) {
						addEvent(WAKES, WAKE_SLOTS, new Event(x, z, now, strength));
					}
					s.wakeX = x;
					s.wakeZ = z;
				}
			} else {
				s.airDy = dy;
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
	private static double surfaceHeight(ClientLevel level, Player player) {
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
			for (int i = 0; i < SPLASHES.size() && i < SPLASH_SLOTS; i++) {
				put(SPLASH_FIRST + i, SPLASHES.get(i), now);
			}
			for (int i = 0; i < WAKES.size() && i < WAKE_SLOTS; i++) {
				put(WAKE_FIRST + i, WAKES.get(i), now);
			}
		}
		for (int i = 0; i < SLOTS; i++) {
			builder.putVec4(DATA[i * 4], DATA[i * 4 + 1], DATA[i * 4 + 2], DATA[i * 4 + 3]);
		}
	}

	private static void put(int slot, Event e, double now) {
		DATA[slot * 4] = wrap(e.x());
		DATA[slot * 4 + 1] = wrap(e.z());
		DATA[slot * 4 + 2] = (float) (now - e.birth());
		DATA[slot * 4 + 3] = e.strength();
	}
}
