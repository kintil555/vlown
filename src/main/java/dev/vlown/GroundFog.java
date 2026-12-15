package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Ground fog data for the Globals block: the layer that follows the ground, its colour, and the stamps the player
 * leaves behind that make the fog part and close again. The fog itself is drawn in groundfog.glsl.
 */
public final class GroundFog {
	/** Stamp slots in the shader. Slot 0 is the player right now, the rest is the trail. */
	public static final int STAMPS = 24;
	/** vec4 entries this class appends to the Globals block. */
	public static final int UBO_VEC4S = 3 + STAMPS;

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

	private static double groundY;
	private static boolean groundKnown;
	private static double prevX;
	private static double prevZ;
	private static double curX;
	private static double curZ;
	private static boolean playerKnown;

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
		if (!Config.get().groundFog) {
			stampCount = 0;
			groundKnown = false;
			playerKnown = false;
			return;
		}
		prevX = playerKnown ? curX : player.getX();
		prevZ = playerKnown ? curZ : player.getZ();
		curX = player.getX();
		curZ = player.getZ();
		playerKnown = true;

		// The layer lies on the ground the player stands on and follows it slowly, so hills rise out of the fog.
		// It only follows while the player touches the ground or water: flying or jumping leaves the fog where it is.
		boolean grounded = player.onGround() || player.isInWater();
		if (!groundKnown) {
			groundY = player.getY();
			groundKnown = true;
		} else if (grounded) {
			double diff = player.getY() - groundY;
			groundY = Math.abs(diff) > 6.0 ? player.getY() : groundY + diff * 0.12;
		}

		boolean inFog = BiomeAtmosphere.fogAmount(1.0F) > 0.05F && player.getY() < groundY + HEIGHT + 0.5;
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

	private static float wrap(double v) {
		return (float) (((v % 1024.0) + 1024.0) % 1024.0);
	}

	/** Always writes the full size so the layout never changes. */
	public static void write(Std140Builder builder) {
		Config c = Config.get();
		// Rim light rides in the zw of the third vec4: strength (0 = off) and the width of the lit edge band.
		float rimStrength = c.rim ? c.rimStrength * 0.08F : 0.0F;
		float rimWidth = Mth.lerp((c.rimWidth - 1) / 9.0F, 0.15F, 0.6F);
		float amount = c.groundFog && groundKnown ? BiomeAtmosphere.fogAmount(partial) : 0.0F;
		double alt = camY - groundY;
		amount *= 1.0F - Math.clamp((float) ((alt - 4.0) / 12.0), 0.0F, 1.0F);
		if (amount < 0.01F) {
			builder.putVec4(0.0F, 0.0F, 0.0F, 1.0F);
			builder.putVec4(0.0F, 0.0F, 0.0F, 0.0F);
			builder.putVec4(0.0F, 0.0F, rimStrength, rimWidth);
			for (int i = 0; i < STAMPS; i++) {
				builder.putVec4(0.0F, 0.0F, 2.0F, 0.0F);
			}
			return;
		}
		float bottom = (float) (groundY - 0.3 - camY);
		// 1 = a few sparse wisps, 10 = about half of the ground covered.
		float threshold = Mth.lerp((c.groundFogAmount - 1) / 9.0F, 0.80F, 0.50F);
		builder.putVec4(amount, bottom, bottom + (float) HEIGHT, threshold);
		BiomeAtmosphere.fogColor(partial, COLOR);
		builder.putVec4(COLOR[0], COLOR[1], COLOR[2], 0.0F);
		builder.putVec4(wrap(camX), wrap(camZ), rimStrength, rimWidth);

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
	}
}
