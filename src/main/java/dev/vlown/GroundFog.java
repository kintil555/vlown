package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Ground fog data for the Globals block: the layer that follows the ground, its colour, and the stamps the player
 * leaves behind that make the fog part and close again. The fog itself is drawn in groundfog.glsl.
 */
public final class GroundFog {
	/** Stamp slots in the shader. Slot 0 is the player right now, the rest is the trail. */
	public static final int STAMPS = 24;
	/** Ground height grid: 32 x 32 cells of 8 blocks, one byte each, 16 bytes per ivec4. Covers 128 blocks each way. */
	private static final int GRID = 32;
	private static final int CELL = 8;
	/** In caves the grid is finer, so it follows the floor of the cave: 2 blocks per cell covers 64 blocks. */
	private static final int CAVE_CELL = 2;
	/** Thickness of the layer in caves. Lower than outside, as the ceilings are. */
	private static final double CAVE_HEIGHT = 2.2;
	/** How far above and below the player's ground a cave floor is searched for. */
	private static final int FLOOR_UP = 8;
	private static final int FLOOR_DOWN = 9;
	/** How far the fog layer is sunk under the surface of the sea: below any sea floor. */
	private static final int SEA_SINK = 64;
	public static final int HEIGHT_VEC4S = GRID * GRID / 16;
	/** vec4 entries this class appends to the Globals block. */
	public static final int UBO_VEC4S = 4 + STAMPS + HEIGHT_VEC4S;

	/** Thickness of the layer above the ground, in blocks. */
	private static final double HEIGHT = 3.0;
	/** Seconds until the fog has closed over a stamp. */
	private static final double LIFE = 4.0;
	/** Blocks between two stamps. */
	private static final double SPACING = 0.75;
	private static final long START = System.nanoTime();

	private static final double[] STAMP_X = new double[STAMPS - 1];
	private static final double[] STAMP_Z = new double[STAMPS - 1];
	private static final double[] STAMP_BORN = new double[STAMPS - 1];
	private static int stampHead;
	private static int stampCount;
	private static double lastStampX;
	private static double lastStampZ;

	/** The camera's player has their eyes in water: there is no fog in the sea. */
	private static boolean underwater;
	private static double groundY;
	private static boolean groundKnown;
	private static double prevX;
	private static double prevZ;
	private static double curX;
	private static double curZ;
	private static boolean playerKnown;

	/** Height of the ground (top of the highest solid block or water) per cell, world anchored: slot = cell & 31. */
	private static final int[] CELL_HEIGHT = new int[GRID * GRID];
	private static ClientLevel heightLevel;
	private static int cell = CELL;
	private static boolean caveMode;
	private static int heightTick;

	private static double camY;
	private static double camX;
	private static double camZ;
	private static float partial;
	private static final float[] COLOR = new float[3];

	private GroundFog() {
	}

	private static double now() {
		return (System.nanoTime() - START) / 1.0e9;
	}

	/** Called every frame while the Globals block is filled, with the camera it is filled for. */
	public static void camera(Vec3 camera, float partialTicks) {
		camX = camera.x;
		camY = camera.y;
		camZ = camera.z;
		partial = partialTicks;
	}

	/** Client tick, after the biome has been eased. */
	static void tick(Minecraft mc, ClientLevel level, LocalPlayer player) {
		Config config = Config.get();
		underwater = player.isUnderWater();
		float surfaceAmount = config.groundFog ? BiomeAtmosphere.fogAmount(1.0F) : 0.0F;
		boolean cave = config.caveDust && BiomeAtmosphere.caveAmount(1.0F) > Math.max(surfaceAmount, 0.01F);
		if (!cave && !config.groundFog) {
			heightLevel = null;
			stampCount = 0;
			groundKnown = false;
			playerKnown = false;
			return;
		}
		caveMode = cave;
		int wantCell = cave ? CAVE_CELL : CELL;
		if (wantCell != cell) {
			cell = wantCell;
			heightLevel = null;
		}
		updateHeights(level, player);
		prevX = playerKnown ? curX : player.getX();
		prevZ = playerKnown ? curZ : player.getZ();
		curX = player.getX();
		curZ = player.getZ();
		playerKnown = true;

		// The layer lies on the ground the player stands on and follows it slowly, so hills rise out of the fog.
		// It only follows while the player stands on the ground: flying, jumping or swimming leaves the fog where it is.
		boolean grounded = player.onGround();
		if (!groundKnown) {
			groundY = player.getY();
			groundKnown = true;
		} else if (grounded) {
			double diff = player.getY() - groundY;
			groundY = Math.abs(diff) > 6.0 ? player.getY() : groundY + diff * 0.12;
		}

		float amountNow = cave ? BiomeAtmosphere.caveAmount(1.0F) : BiomeAtmosphere.fogAmount(1.0F);
		boolean inFog = amountNow > 0.05F && player.getY() < groundY + (cave ? CAVE_HEIGHT : HEIGHT) + 0.5;
		if (!inFog) {
			return;
		}
		double dx = curX - lastStampX;
		double dz = curZ - lastStampZ;
		if (stampCount == 0 || dx * dx + dz * dz >= SPACING * SPACING) {
			stampHead = (stampHead + 1) % STAMP_X.length;
			STAMP_X[stampHead] = curX;
			STAMP_Z[stampHead] = curZ;
			STAMP_BORN[stampHead] = now();
			stampCount = Math.min(stampCount + 1, STAMP_X.length);
			lastStampX = curX;
			lastStampZ = curZ;
		}
	}

	/** Refreshes a quarter of the height grid per tick. The height of a cell is the lowest of four samples, so a trunk does not lift it. */
	private static void updateHeights(ClientLevel level, LocalPlayer player) {
		if (heightLevel != level) {
			java.util.Arrays.fill(CELL_HEIGHT, Integer.MIN_VALUE);
			heightLevel = level;
		}
		int pcx = Math.floorDiv(Mth.floor(player.getX()), cell);
		int pcz = Math.floorDiv(Mth.floor(player.getZ()), cell);
		int ref = Mth.floor(groundKnown ? groundY : player.getY());
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int phase = heightTick++ & 3;
		for (int k = phase; k < GRID * GRID; k += 4) {
			int sx = k & (GRID - 1);
			int sz = k / GRID;
			// The one cell of the window around the player that lives in this slot.
			int cx = pcx - GRID / 2 + Math.floorMod(sx - (pcx - GRID / 2), GRID);
			int cz = pcz - GRID / 2 + Math.floorMod(sz - (pcz - GRID / 2), GRID);
			int x = cx * cell;
			int z = cz * cell;
			if (!level.hasChunk(x >> 4, z >> 4) || !level.hasChunk((x + cell - 1) >> 4, (z + cell - 1) >> 4)) {
				CELL_HEIGHT[k] = Integer.MIN_VALUE;
				continue;
			}
			if (caveMode) {
				CELL_HEIGHT[k] = caveFloor(level, pos, x + cell / 2, z + cell / 2, ref);
				continue;
			}
			int h = columnTop(level, pos, x + 2, z + 2);
			h = Math.min(h, columnTop(level, pos, x + 6, z + 2));
			h = Math.min(h, columnTop(level, pos, x + 2, z + 6));
			h = Math.min(h, columnTop(level, pos, x + 6, z + 6));
			CELL_HEIGHT[k] = h;
		}
	}

	/**
	 * Top of the ground in a column. Under water there is no fog: the layer is sunk far below the surface there, so it
	 * never shows in the sea or on the water, and ramps down towards the shore through the interpolation. (The ocean
	 * floor heightmap is not available on the client, so the water is found from the top block itself.)
	 */
	private static int columnTop(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int z) {
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		return level.getFluidState(pos.set(x, top - 1, z)).is(FluidTags.WATER) ? top - SEA_SINK : top;
	}

	/**
	 * Height of the cave floor in a column: the surface of a solid block with air above it that lies closest to the
	 * ground the player stands on. Columns without such a floor take the player's ground height.
	 */
	private static int caveFloor(ClientLevel level, BlockPos.MutableBlockPos pos, int x, int z, int ref) {
		int best = ref;
		int bestDistance = Integer.MAX_VALUE;
		BlockState below = level.getBlockState(pos.set(x, ref - FLOOR_DOWN - 1, z));
		for (int y = ref - FLOOR_DOWN; y <= ref + FLOOR_UP; y++) {
			BlockState here = level.getBlockState(pos.set(x, y, z));
			if (here.isAir() && below.isFaceSturdy(level, pos.set(x, y - 1, z), Direction.UP)) {
				int distance = Math.abs(y - ref);
				if (distance < bestDistance) {
					bestDistance = distance;
					best = y;
				}
			}
			below = here;
		}
		return best;
	}

	private static float wrap(double v) {
		return (float) (((v % 1024.0) + 1024.0) % 1024.0);
	}

	/** Always writes the full size so the layout never changes. */
	public static void write(Std140Builder builder) {
		Config c = Config.get();
		// Rim light rides in the zw of the third vec4: strength (0 = off) and the width of the edge line in blocks.
		float rimStrength = c.rim ? c.rimStrength * 0.08F : 0.0F;
		float rimWidth = Mth.lerp((c.rimWidth - 1) / 9.0F, 0.02F, 0.12F);
		// The fog is part of the world: it only depends on the biome, never on where the camera is.
		float amount = !groundKnown || underwater ? 0.0F
				: caveMode ? (c.caveDust ? BiomeAtmosphere.caveAmount(partial) : 0.0F)
				: (c.groundFog ? BiomeAtmosphere.fogAmount(partial) : 0.0F);
		int base = Mth.floor(camY) - 128;
		if (amount < 0.01F) {
			builder.putVec4(0.0F, 0.0F, 0.0F, 1.0F);
			builder.putVec4(0.0F, 0.0F, 0.0F, 0.0F);
			builder.putVec4(0.0F, 0.0F, rimStrength, rimWidth);
			builder.putVec4(1.0F / CELL, 0.0F, 1.0F, Stickman.cell());
			for (int i = 0; i < STAMPS; i++) {
				builder.putVec4(0.0F, 0.0F, 2.0F, 0.0F);
			}
			for (int i = 0; i < HEIGHT_VEC4S; i++) {
				builder.putIVec4(0, 0, 0, 0);
			}
			return;
		}
		// 1 = a few sparse wisps, 10 = about half of the ground covered.
		float threshold = caveMode ? Mth.lerp((c.caveDustAmount - 1) / 9.0F, 0.68F, 0.36F)
				: Mth.lerp((c.groundFogAmount - 1) / 9.0F, 0.80F, 0.50F);
		// y = camera height in the world, z = thickness of the layer above the ground.
		builder.putVec4(amount, (float) camY, (float) (caveMode ? CAVE_HEIGHT : HEIGHT), threshold);
		if (caveMode) {
			BiomeAtmosphere.caveColor(partial, COLOR);
		} else {
			BiomeAtmosphere.fogColor(partial, COLOR);
		}
		// w = world height that byte 0 of the height grid stands for.
		builder.putVec4(COLOR[0], COLOR[1], COLOR[2], (float) base);
		builder.putVec4(wrap(camX), wrap(camZ), rimStrength, rimWidth);
		builder.putVec4(1.0F / cell, caveMode ? 1.0F : 0.0F, caveMode ? 2.0F : 1.0F, Stickman.cell());

		builder.putVec4(wrap(Mth.lerp(partial, prevX, curX)), wrap(Mth.lerp(partial, prevZ, curZ)), 0.0F, 1.0F);
		double now = now();
		int written = 1;
		for (int i = 0; i < stampCount && written < STAMPS; i++) {
			int slot = Math.floorMod(stampHead - i, STAMP_X.length);
			float age = (float) ((now - STAMP_BORN[slot]) / LIFE);
			if (age >= 1.0F) {
				break;
			}
			builder.putVec4(wrap(STAMP_X[slot]), wrap(STAMP_Z[slot]), age, 1.0F);
			written++;
		}
		for (; written < STAMPS; written++) {
			builder.putVec4(0.0F, 0.0F, 2.0F, 0.0F);
		}

		// Cells whose chunk is not loaded take the height of the ground the player stands on.
		int fallback = Mth.floor(groundY);
		for (int i = 0; i < HEIGHT_VEC4S; i++) {
			int a = 0;
			int b = 0;
			int cc = 0;
			int d = 0;
			for (int j = 0; j < 16; j++) {
				int h = CELL_HEIGHT[i * 16 + j];
				int v = Math.clamp((h == Integer.MIN_VALUE ? fallback : h) - base, 0, 255);
				int shift = (j & 3) * 8;
				switch (j >> 2) {
					case 0 -> a |= v << shift;
					case 1 -> b |= v << shift;
					case 2 -> cc |= v << shift;
					default -> d |= v << shift;
				}
			}
			builder.putIVec4(a, b, cc, d);
		}
	}
}
