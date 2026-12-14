package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import java.util.HashMap;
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
 * Wave simulation for water the player moves through. The method follows the Wakes mod: a height field that obeys a
 * damped 2D wave equation, fed by line impulses behind moving swimmers and disc impulses when someone lands in the
 * water. The V pattern, the crest lines inside it and the fading all come out of the simulation, nothing is drawn
 * from a template. The field covers a window around the local player and is handed to the water shader through the
 * Globals uniform block, one byte per cell.
 */
public final class WaterInteraction {
	/** Cells per block. */
	public static final int RES = 8;
	/** Window size in blocks. */
	public static final int BLOCKS = 15;
	/** Window size in cells. */
	public static final int N = RES * BLOCKS;
	/** ivec4 entries holding the packed field: four cells per int, four ints per entry. */
	public static final int GRID_IVEC4S = N * N / 16;
	/** Extra vec4-sized entries appended to the Globals block: parameters, grid info and the grid. */
	public static final int UBO_VEC4S = 2 + GRID_IVEC4S;

	private static final float PROPAGATION = 0.95F;
	private static final float DECAY = 0.5F;
	private static final float TRAIL_STRENGTH = 20.0F;
	private static final float SPLASH_STRENGTH = 100.0F;
	/** Water depth at the feet below which nothing happens: wet toes do not make waves. */
	private static final double MIN_DEPTH = 0.3;
	private static final float[] FOAM_WIDTHS = {0.40F, 0.50F, 0.60F, 0.72F};
	private static final long START = System.nanoTime();

	private static final float ALPHA = (float) Math.pow(PROPAGATION * RES / 20.0F, 2.0);
	private static final float BETA = (float) (Math.log(10.0F * DECAY + 10.0F) / Math.log(20.0));

	private static float[][] u0 = new float[N + 2][N + 2];
	private static float[][] u1 = new float[N + 2][N + 2];
	private static float[][] u2 = new float[N + 2][N + 2];
	private static final float[][] INITIAL = new float[N + 2][N + 2];
	private static final boolean[] WATER = new boolean[BLOCKS * BLOCKS];
	private static final int[] PACKED = new int[GRID_IVEC4S * 4];
	private static final Map<UUID, State> STATES = new HashMap<>();

	private static ClientLevel lastLevel;
	private static boolean active;
	private static int originX;
	private static int originZ;
	private static int waterY = Integer.MIN_VALUE;
	private static int tickId;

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

		int surfaceY = surfaceBlockY(level, local);
		if (surfaceY != Integer.MIN_VALUE) {
			if (surfaceY != waterY) {
				waterY = surfaceY;
				updateMask(level);
			}
		}
		if (moved || tickId % 10 == 0) {
			updateMask(level);
		}

		for (Player player : level.players()) {
			if (player.isSpectator()) {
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
				s.lastY = player.getY();
			}
			double dy = player.getY() - s.lastY;
			s.lastY = player.getY();
			double mx = x - s.prevX;
			double mz = z - s.prevZ;
			double speed = Math.sqrt(mx * mx + mz * mz);

			double surface = surfaceHeight(level, player);
			double depth = Double.isNaN(surface) ? 0.0 : surface - player.getY();
			boolean inWater = depth > MIN_DEPTH;
			if (inWater && inWindow(x, z)) {
				float submerged = (float) Math.clamp((depth - MIN_DEPTH) / 0.7, 0.0, 1.0);
				if (!s.inWater && s.airDy < -0.05) {
					float value = (float) Math.min(60.0, SPLASH_STRENGTH * -s.airDy) * (RES / 16.0F);
					addDisc(x, z, 0.45, value);
				}
				if (speed > 0.01) {
					float value = TRAIL_STRENGTH * (float) speed * submerged * (RES / 16.0F);
					addTrail(s.prevX, s.prevZ, x, z, 0.8 * player.getBbWidth() / 2.0, value);
				}
			} else if (!inWater) {
				s.airDy = dy;
			}
			s.inWater = inWater;
			s.prevX = x;
			s.prevZ = z;
		}
		STATES.values().removeIf(s -> s.seen != tickId);

		step();
		pack();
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
	}

	private static boolean inWindow(double x, double z) {
		return x >= originX && x < originX + BLOCKS && z >= originZ && z < originZ + BLOCKS;
	}

	/** Moves the window and keeps the waves that are still inside it. */
	private static void recenter(int newX, int newZ) {
		if (active) {
			int dx = (newX - originX) * RES;
			int dz = (newZ - originZ) * RES;
			float[][] n0 = new float[N + 2][N + 2];
			float[][] n1 = new float[N + 2][N + 2];
			float[][] n2 = new float[N + 2][N + 2];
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

	/** Packs the wave height of every cell into a byte: the sigmoid of the average of the last three steps. */
	private static void pack() {
		java.util.Arrays.fill(PACKED, 0);
		for (int z = 0; z < N; z++) {
			for (int x = 0; x < N; x++) {
				float avg = (u0[z + 1][x + 1] + u1[z + 1][x + 1] + u2[z + 1][x + 1]) / 3.0F;
				float s = 1.0F / (1.0F + (float) Math.exp(-0.1F * avg));
				int b = Math.clamp(Math.round(s * 255.0F), 0, 255);
				int idx = z * N + x;
				PACKED[idx >> 2] |= b << (8 * (idx & 3));
			}
		}
	}

	/** Block y of the top water block in the column at the player's feet, or MIN_VALUE when there is none. */
	private static int surfaceBlockY(ClientLevel level, Player player) {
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
	private static double surfaceHeight(ClientLevel level, Player player) {
		int y = surfaceBlockY(level, player);
		if (y == Integer.MIN_VALUE) {
			return Double.NaN;
		}
		BlockPos pos = new BlockPos((int) Math.floor(player.getX()), y, (int) Math.floor(player.getZ()));
		FluidState fluid = level.getFluidState(pos);
		return y + fluid.getHeight(level, pos);
	}

	/** Appends the Vlown part of the Globals block. Always writes the full size so the layout never changes. */
	public static void write(Std140Builder builder) {
		Config c = Config.get();
		builder.putVec4(Math.max(1, c.ditherSize), FOAM_WIDTHS[Math.clamp(c.foamWidth, 0, 3)],
				(float) (now() % 4096.0), 0.0F);
		boolean on = active && c.interaction && lastLevel != null;
		builder.putVec4(Math.floorMod(originX, 1024), Math.floorMod(originZ, 1024), on ? 1.0F : 0.0F, 0.0F);
		for (int i = 0; i < GRID_IVEC4S; i++) {
			if (on) {
				builder.putIVec4(PACKED[i * 4], PACKED[i * 4 + 1], PACKED[i * 4 + 2], PACKED[i * 4 + 3]);
			} else {
				builder.putIVec4(0x80808080, 0x80808080, 0x80808080, 0x80808080);
			}
		}
	}
}
