package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import java.util.HashMap;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.level.material.FluidState;

/**
 * Wave simulation for water that players, mobs and boats move through. The method follows the Wakes mod: a height field that obeys a
 * damped 2D wave equation, fed by line impulses behind moving swimmers and disc impulses when someone lands in the
 * water. The V pattern, the crest lines inside it and the fading all come out of the simulation, nothing is drawn
 * from a template. The field covers a window around the local player and is handed to the water shader through the
 * Globals uniform block, one byte per cell.
 */
public final class WaterInteraction {
	/** Cells per block. */
	public static final int RES = 8;
	/** Window size in blocks. */
	public static final int BLOCKS = 14;
	/** Window size in cells. */
	public static final int N = RES * BLOCKS;
	/** ivec4 entries holding the packed field: four cells per int, four ints per entry. */
	public static final int GRID_IVEC4S = N * N / 16;
	/** Extra vec4-sized entries appended to the Globals block: parameters, grid info and the grid. */
	/** Cells per side of the wave front coverage, which has half the resolution of the height field. */
	public static final int FRONT_N = N / 2;
	/** ivec4 entries holding the wave front coverage: four bits per cell. */
	public static final int FRONT_IVEC4S = (FRONT_N * FRONT_N + 31) / 32;
	public static final int UBO_VEC4S = 2 + GRID_IVEC4S + FRONT_IVEC4S + Clouds.UBO_VEC4S + GroundFog.UBO_VEC4S + Glow.UBO_VEC4S;

	private static final float PROPAGATION = 0.95F;
	private static final float DECAY = 0.5F;
	private static final float TRAIL_STRENGTH = 20.0F;
	private static final float SPLASH_STRENGTH = 100.0F;
	/** Water depth at the feet below which nothing happens: wet toes do not make waves. */
	private static final double MIN_DEPTH = 0.3;
	/** Blocks per tick above which a swimmer throws spray. */
	private static final double SPRAY_SPEED = 0.11;
	private static final double SPRAY_DISTANCE_SQ = 32.0 * 32.0;
	private static final double TRACK_DISTANCE_SQ = 48.0 * 48.0;
	private static final int SPRAY_BUDGET = 48;
	private static final float[] FOAM_WIDTHS = {0.07F, 0.10F, 0.14F, 0.20F};
	private static final long START = System.nanoTime();

	private static final float ALPHA = (float) Math.pow(PROPAGATION * RES / 20.0F, 2.0);
	private static final float BETA = (float) (Math.log(10.0F * DECAY + 10.0F) / Math.log(20.0));

	private static float[][] u0 = new float[N + 2][N + 2];
	private static float[][] u1 = new float[N + 2][N + 2];
	private static float[][] u2 = new float[N + 2][N + 2];
	private static final float[][] INITIAL = new float[N + 2][N + 2];
	private static final boolean[] WATER = new boolean[BLOCKS * BLOCKS];
	private static final int[] PACKED = new int[GRID_IVEC4S * 4];
	private static final int[] FRONT = new int[FRONT_IVEC4S * 4];
	private static final float[] AMPLITUDE = new float[N * N];
	private static final float[] SCRATCH = new float[N * N];
	/** Wave height (before the sigmoid) above which a cell counts as disturbed. */
	private static final float FRONT_THRESHOLD = 0.6F;
	private static final int BLUR_PASSES = 5;
	/** Cells along the window border over which waves fade out. */
	private static final int EDGE_FADE = 12;
	private static boolean anyWaves;
	/** Wave height below which the whole field is invisible: one byte of the packed sigmoid does not change. */
	private static final float IDLE_EPS = 0.05F;
	/** True while every wave array is zero, so the simulation and the packing can be skipped. */
	private static boolean idle = true;
	/** Spare arrays for recenter, so moving the window does not allocate. */
	private static float[][] s0 = new float[N + 2][N + 2];
	private static float[][] s1 = new float[N + 2][N + 2];
	private static float[][] s2 = new float[N + 2][N + 2];
	private static final Map<UUID, State> STATES = new HashMap<>();

	private static ClientLevel lastLevel;
	private static boolean active;
	private static int originX;
	private static int originZ;
	private static int waterY = Integer.MIN_VALUE;
	private static int tickId;
	private static int sprayBudget;

	/** Partial tick of the frame being rendered, set by the Globals mixin before {@link #write}. */
	public static float partialTick;

	private static final class State {
		boolean init;
		boolean inWater;
		int seen;
		double prevX;
		double prevZ;
		double lastY;
		double airDy;
		double hx = 1.0;
		double hz = 0.0;
		double distSq;
		float width = 0.6F;
	}

	private WaterInteraction() {
	}

	private static double now() {
		return (System.nanoTime() - START) / 1.0e9;
	}

	/** Client tick: feeds the simulation with what swimmers do and advances it by one step. */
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
		tickId++;

		Player local = mc.player;
		int bx = (int) Math.floor(local.getX());
		int bz = (int) Math.floor(local.getZ());
		boolean moved = !active || Math.abs(bx - (originX + BLOCKS / 2)) > 3 || Math.abs(bz - (originZ + BLOCKS / 2)) > 3;
		if (moved) {
			recenter(bx - BLOCKS / 2, bz - BLOCKS / 2);
		}

		boolean maskDirty = moved || tickId % 10 == 0;
		int surfaceY = surfaceBlockY(level, local);
		if (surfaceY != Integer.MIN_VALUE && surfaceY != waterY) {
			waterY = surfaceY;
			maskDirty = true;
		}
		if (maskDirty) {
			updateMask(level);
		}

		sprayBudget = SPRAY_BUDGET;
		for (Entity player : level.entitiesForRendering()) {
			boolean isPlayer = player instanceof Player;
			if (!(isPlayer || player instanceof LivingEntity || player instanceof AbstractBoat) || player.isSpectator()
					|| player.isRemoved() || player.isPassenger()) {
				continue;
			}
			double distSq = player.distanceToSqr(local);
			if (distSq > TRACK_DISTANCE_SQ) {
				continue;
			}
			State s = STATES.computeIfAbsent(player.getUUID(), k -> new State());
			s.seen = tickId;
			s.distSq = distSq;
			s.width = Math.max(0.4F, player.getBbWidth());
			double x = player.getX();
			double z = player.getZ();
			if (!s.init) {
				s.init = true;
				s.prevX = x;
				s.prevZ = z;
				s.lastY = player.getY();
			}
			double dy = player.getY() - s.lastY;
			s.lastY = player.getY();
			double mx = x - s.prevX;
			double mz = z - s.prevZ;
			double speed = Math.sqrt(mx * mx + mz * mz);

			// Only entities the game says are in water need the column scan; land mobs skip it.
			double surface = player.isInWater() ? surfaceHeight(level, player) : Double.NaN;
			double depth = Double.isNaN(surface) ? 0.0 : surface - player.getY();
			// Same rule as Wakes: in water, with the top of the hitbox above the surface. Boats float with their hull
			// barely under it, so they have no minimum depth; players and mobs need more than wet toes.
			boolean boat = player instanceof AbstractBoat;
			double minDepth = boat ? -1.0 : (isPlayer ? MIN_DEPTH : 0.2);
			boolean inWater = !Double.isNaN(surface) && player.isInWater() && player.getBoundingBox().maxY > surface
					&& depth > minDepth;
			if (inWater) {
				if (speed > 0.015) {
					s.hx += (mx / speed - s.hx) * 0.3;
					s.hz += (mz / speed - s.hz) * 0.3;
					double len = Math.sqrt(s.hx * s.hx + s.hz * s.hz);
					if (len > 1.0e-4) {
						s.hx /= len;
						s.hz /= len;
					}
				}
				boolean entry = !s.inWater && s.airDy < -0.05;
				if (inWindow(x, z)) {
					float submerged = boat ? 1.6F : (float) Math.clamp((depth - minDepth) / 0.7, 0.0, 1.0);
					if (entry) {
						float value = (float) Math.min(60.0, SPLASH_STRENGTH * -s.airDy) * (RES / 16.0F);
						addDisc(x, z, 0.45, value);
					}
					if (speed > 0.01) {
						float value = TRAIL_STRENGTH * (float) speed * submerged * (RES / 16.0F);
						addTrail(s.prevX, s.prevZ, x, z, 0.8 * player.getBbWidth() / 2.0, value);
					}
				}
				if (entry) {
					burst(level, s, x, surface, z, (float) Math.clamp(-s.airDy * 1.6, 0.12, 1.0));
				}
				if (speed > SPRAY_SPEED && s.distSq < SPRAY_DISTANCE_SQ) {
					spray(level, s, x, surface, z, speed);
				}
			} else {
				s.airDy = dy;
			}
			s.inWater = inWater;
			s.prevX = x;
			s.prevZ = z;
		}
		STATES.values().removeIf(s -> s.seen != tickId);

		if (idle) {
			return;
		}
		step();
		if (pack() < IDLE_EPS) {
			settle();
		}
	}

	/** Waves are gone: zero everything once, and from now on skip the simulation until the next impulse. */
	private static void settle() {
		for (int z = 0; z < N + 2; z++) {
			java.util.Arrays.fill(u0[z], 0.0F);
			java.util.Arrays.fill(u1[z], 0.0F);
			java.util.Arrays.fill(u2[z], 0.0F);
			java.util.Arrays.fill(INITIAL[z], 0.0F);
		}
		java.util.Arrays.fill(PACKED, 0x80808080);
		java.util.Arrays.fill(FRONT, 0);
		anyWaves = false;
		idle = true;
	}

	private static void clear() {
		STATES.clear();
		active = false;
		waterY = Integer.MIN_VALUE;
		for (int z = 0; z < N + 2; z++) {
			java.util.Arrays.fill(u0[z], 0.0F);
			java.util.Arrays.fill(u1[z], 0.0F);
			java.util.Arrays.fill(u2[z], 0.0F);
			java.util.Arrays.fill(INITIAL[z], 0.0F);
		}
		java.util.Arrays.fill(PACKED, 0x80808080);
		java.util.Arrays.fill(FRONT, 0);
		anyWaves = false;
		idle = true;
	}

	private static boolean inWindow(double x, double z) {
		return x >= originX && x < originX + BLOCKS && z >= originZ && z < originZ + BLOCKS;
	}

	/** Moves the window and keeps the waves that are still inside it. */
	private static void recenter(int newX, int newZ) {
		if (active) {
			int dx = (newX - originX) * RES;
			int dz = (newZ - originZ) * RES;
			float[][] n0 = s0;
			float[][] n1 = s1;
			float[][] n2 = s2;
			for (int z = 0; z < N + 2; z++) {
				java.util.Arrays.fill(n0[z], 0.0F);
				java.util.Arrays.fill(n1[z], 0.0F);
				java.util.Arrays.fill(n2[z], 0.0F);
			}
			for (int z = 1; z <= N; z++) {
				for (int x = 1; x <= N; x++) {
					int ox = x + dx;
					int oz = z + dz;
					if (ox >= 1 && ox <= N && oz >= 1 && oz <= N) {
						n0[z][x] = u0[oz][ox];
						n1[z][x] = u1[oz][ox];
						n2[z][x] = u2[oz][ox];
					}
				}
			}
			s0 = u0;
			s1 = u1;
			s2 = u2;
			u0 = n0;
			u1 = n1;
			u2 = n2;
			for (int z = 0; z < N + 2; z++) {
				java.util.Arrays.fill(INITIAL[z], 0.0F);
			}
		}
		originX = newX;
		originZ = newZ;
		active = true;
	}

	/** A block carries waves when it is water with nothing but air above it. */
	private static void updateMask(ClientLevel level) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int bz = 0; bz < BLOCKS; bz++) {
			for (int bx = 0; bx < BLOCKS; bx++) {
				boolean ok = false;
				if (waterY != Integer.MIN_VALUE) {
					pos.set(originX + bx, waterY, originZ + bz);
					if (level.getFluidState(pos).is(FluidTags.WATER)) {
						pos.move(Direction.UP);
						ok = level.getFluidState(pos).isEmpty();
					}
				}
				WATER[bz * BLOCKS + bx] = ok;
			}
		}
	}

	private static void setInitial(double wx, double wz, float value) {
		int cx = (int) Math.floor((wx - originX) * RES);
		int cz = (int) Math.floor((wz - originZ) * RES);
		for (int j = -1; j <= 1; j++) {
			for (int i = -1; i <= 1; i++) {
				int x = cx + i;
				int z = cz + j;
				if (x >= 0 && x < N && z >= 0 && z < N && WATER[(z / RES) * BLOCKS + (x / RES)]) {
					INITIAL[z + 1][x + 1] = Math.max(INITIAL[z + 1][x + 1], value);
					idle = false;
				}
			}
		}
	}

	private static void addDisc(double cx, double cz, double radius, float value) {
		double step = 1.0 / RES;
		for (double dz = -radius; dz <= radius; dz += step) {
			for (double dx = -radius; dx <= radius; dx += step) {
				if (dx * dx + dz * dz <= radius * radius) {
					setInitial(cx + dx, cz + dz, value);
				}
			}
		}
	}

	/** A line impulse across the swimmer's width along the path of the last tick, as Wakes does for entities. */
	private static void addTrail(double fromX, double fromZ, double toX, double toZ, double halfWidth, float value) {
		double dx = toX - fromX;
		double dz = toZ - fromZ;
		double len = Math.sqrt(dx * dx + dz * dz);
		if (len < 1.0e-6) {
			return;
		}
		double nx = -dz / len;
		double nz = dx / len;
		int steps = Math.max(1, (int) Math.ceil(len * RES * 2));
		for (int i = 0; i <= steps; i++) {
			double t = (double) i / steps;
			double cx = fromX + dx * t;
			double cz = fromZ + dz * t;
			for (double j = -halfWidth; j <= halfWidth; j += 0.5 / RES) {
				setInitial(cx + nx * j, cz + nz * j, value);
			}
		}
	}

	/** One step of the damped wave equation on the whole window. */
	private static void step() {
		for (int z = 1; z <= N; z++) {
			for (int x = 1; x <= N; x++) {
				u0[z][x] += INITIAL[z][x];
				INITIAL[z][x] = 0.0F;
				u2[z][x] = u1[z][x];
				u1[z][x] = u0[z][x];
			}
		}
		for (int z = 1; z <= N; z++) {
			int row = ((z - 1) / RES) * BLOCKS;
			for (int x = 1; x <= N; x++) {
				if (!WATER[row + (x - 1) / RES]) {
					u0[z][x] = 0.0F;
					u1[z][x] = 0.0F;
					u2[z][x] = 0.0F;
					continue;
				}
				float lap = 0.5F * u1[z - 1][x] + 0.25F * u1[z - 1][x + 1] + 0.5F * u1[z][x + 1]
						+ 0.25F * u1[z + 1][x + 1] + 0.5F * u1[z + 1][x] + 0.25F * u1[z + 1][x - 1]
						+ 0.5F * u1[z][x - 1] + 0.25F * u1[z - 1][x - 1] - 3.0F * u1[z][x];
				u0[z][x] = (ALPHA * lap + 2.0F * u1[z][x] - u2[z][x]) * BETA;
			}
		}
	}

	/**
	 * Packs the wave height of every cell into a byte (the sigmoid of the average of the last three steps), and the
	 * disturbed region (blurred wave height above a threshold) into four bits per half resolution cell. The shader draws the
	 * continuous foam line of the V and of splashes along the smooth contour of that region.
	 */
	private static float pack() {
		java.util.Arrays.fill(PACKED, 0);
		java.util.Arrays.fill(FRONT, 0);
		boolean any = false;
		float peak = 0.0F;
		for (int z = 0; z < N; z++) {
			for (int x = 0; x < N; x++) {
				float avg = (u0[z + 1][x + 1] + u1[z + 1][x + 1] + u2[z + 1][x + 1]) / 3.0F;
				// Waves fade out towards the window border instead of being cut off in a straight line.
				avg *= Math.min(1.0F, edgeDistance(x, z) / (float) EDGE_FADE);
				float s = 1.0F / (1.0F + (float) Math.exp(-0.1F * avg));
				int b = Math.clamp(Math.round(s * 255.0F), 0, 255);
				int idx = z * N + x;
				PACKED[idx >> 2] |= b << (8 * (idx & 3));
				float height = Math.abs(avg);
				AMPLITUDE[idx] = height;
				any |= height > FRONT_THRESHOLD;
				peak = Math.max(peak, Math.max(height, Math.abs(u0[z + 1][x + 1])));
			}
		}
		anyWaves = any;
		if (!any) {
			return peak;
		}
		// A round blur closes the gaps where the wave height crosses zero and rounds off the outline of the wake.
		for (int pass = 0; pass < BLUR_PASSES; pass++) {
			blur(AMPLITUDE, SCRATCH, 1, 0);
			blur(SCRATCH, AMPLITUDE, 0, 1);
		}
		// Coverage at half resolution, four bits per cell, 0.5 on the threshold. It is a gradient rather than a mask,
		// so the contour the shader draws as the foam line is a smooth curve.
		for (int z = 0; z < FRONT_N; z++) {
			for (int x = 0; x < FRONT_N; x++) {
				int i = 2 * z * N + 2 * x;
				float height = 0.25F * (AMPLITUDE[i] + AMPLITUDE[i + 1] + AMPLITUDE[i + N] + AMPLITUDE[i + N + 1]);
				int level = Math.clamp(Math.round(height / (2.0F * FRONT_THRESHOLD) * 15.0F), 0, 15);
				int idx = z * FRONT_N + x;
				FRONT[idx >> 3] |= level << (4 * (idx & 7));
			}
		}
		return peak;
	}

	private static int edgeDistance(int x, int z) {
		return Math.min(Math.min(x, z), Math.min(N - 1 - x, N - 1 - z));
	}

	/** One direction of a separable binomial blur. */
	private static void blur(float[] from, float[] to, int dx, int dz) {
		for (int z = 0; z < N; z++) {
			for (int x = 0; x < N; x++) {
				int idx = z * N + x;
				int step = dz * N + dx;
				float before = x >= dx && z >= dz ? from[idx - step] : from[idx];
				float after = x < N - dx && z < N - dz ? from[idx + step] : from[idx];
				to[idx] = 0.25F * before + 0.5F * from[idx] + 0.25F * after;
			}
		}
	}

	/** Block y of the top water block in the column at the player's feet, or MIN_VALUE when there is none. */
	private static int surfaceBlockY(ClientLevel level, Entity player) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(
				(int) Math.floor(player.getX()), (int) Math.floor(player.getY()), (int) Math.floor(player.getZ()));
		if (!level.getFluidState(pos).is(FluidTags.WATER)) {
			return Integer.MIN_VALUE;
		}
		for (int i = 0; i < 12; i++) {
			pos.move(Direction.UP);
			if (!level.getFluidState(pos).is(FluidTags.WATER)) {
				pos.move(Direction.DOWN);
				break;
			}
		}
		return pos.getY();
	}

	/** Height of the water surface in the column at the player's feet, or NaN when the feet are not in water. */
	private static double surfaceHeight(ClientLevel level, Entity player) {
		int y = surfaceBlockY(level, player);
		if (y == Integer.MIN_VALUE) {
			return Double.NaN;
		}
		BlockPos pos = new BlockPos((int) Math.floor(player.getX()), y, (int) Math.floor(player.getZ()));
		FluidState fluid = level.getFluidState(pos);
		return y + fluid.getHeight(level, pos);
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

	/** Appends the Vlown part of the Globals block. Always writes the full size so the layout never changes. */
	public static void write(Std140Builder builder) {
		Config c = Config.get();
		builder.putVec4(Math.max(1, c.ditherSize), FOAM_WIDTHS[Math.clamp(c.foamWidth, 0, 3)],
				(float) (now() % 4096.0), c.biomeFoam ? 1.0F : 0.0F);
		boolean on = active && c.interaction && lastLevel != null;
		// Grid valid only while waves exist; the shader then skips every wave field lookup on calm water.
		builder.putVec4(Math.floorMod(originX, 1024), Math.floorMod(originZ, 1024), on && !idle ? 1.0F : 0.0F,
				on && anyWaves ? 1.0F : 0.0F);
		for (int i = 0; i < GRID_IVEC4S; i++) {
			if (on) {
				builder.putIVec4(PACKED[i * 4], PACKED[i * 4 + 1], PACKED[i * 4 + 2], PACKED[i * 4 + 3]);
			} else {
				builder.putIVec4(0x80808080, 0x80808080, 0x80808080, 0x80808080);
			}
		}
		for (int i = 0; i < FRONT_IVEC4S; i++) {
			if (on) {
				builder.putIVec4(FRONT[i * 4], FRONT[i * 4 + 1], FRONT[i * 4 + 2], FRONT[i * 4 + 3]);
			} else {
				builder.putIVec4(0, 0, 0, 0);
			}
		}
		Clouds.write(builder);
		GroundFog.write(builder);
		Glow.write(builder);
	}
}
