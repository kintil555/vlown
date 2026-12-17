package dev.vlown;

import com.mojang.blaze3d.buffers.Std140Builder;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Ghibli cloud data for the Globals block: settings, light direction and the camera's absolute cloud cell. */
public final class Clouds {
	/** vec4 entries this class appends to the Globals block. */
	public static final int UBO_VEC4S = 4;
	/** Size of vanilla's clouds.png in cells. Per-cloud variation repeats with it. */
	private static final int TEXTURE_CELLS = 256;
	/** Cube edge in blocks for each Cube size step. All divide a 12 block cloud cell, so cubes line up between clouds. */
	private static final float[] CUBE = {0.5F, 0.75F, 1.0F, 1.5F, 2.0F, 3.0F, 4.0F, 6.0F};
	private static final double CELL = 12.0;
	private static final long TICKS_PER_CELL = 400L;
	private static final float BLOCKS_PER_TICK = 0.030000001F;

	private static volatile float lightX;
	private static volatile float lightY = 1.0F;
	private static volatile float lightZ;
	private static volatile float daylight = 1.0F;
	private static volatile float cellX;
	private static volatile float cellZ;

	private Clouds() {
	}

	/** Called once per frame before the clouds pass. Angles are in radians as in SkyRenderState. */
	public static void capture(float sunAngle, float moonAngle, long gameTime, float partialTicks, Vec3 camera) {
		// The sky is rotated by Y -90 then X angle: the body sits at (-sin a, cos a, 0), east is +x.
		float sx = -Mth.sin(sunAngle);
		float sy = Mth.cos(sunAngle);
		float mx = -Mth.sin(moonAngle);
		float my = Mth.cos(moonAngle);
		float day = Math.clamp((sy + 0.1F) / 0.25F, 0.0F, 1.0F);
		day = day * day * (3.0F - 2.0F * day);
		float x = Mth.lerp(day, mx, sx);
		float y = Mth.lerp(day, my, sy);
		float len = Math.max(1.0E-4F, Mth.sqrt(x * x + y * y));
		lightX = x / len;
		lightY = y / len;
		lightZ = 0.0F;
		daylight = day;

		// Same drift as CloudRenderer.prepare, so the cell numbers match the mesh.
		float offset = (float) (gameTime % (TEXTURE_CELLS * TICKS_PER_CELL)) + partialTicks;
		double cloudX = camera.x + offset * BLOCKS_PER_TICK;
		double cloudZ = camera.z + 3.96F;
		cellX = Math.floorMod((long) Math.floor(cloudX / CELL), (long) TEXTURE_CELLS);
		cellZ = Math.floorMod((long) Math.floor(cloudZ / CELL), (long) TEXTURE_CELLS);
	}

	/** Always writes the full size so the block layout never changes. */
	public static void write(Std140Builder builder) {
		Config c = Config.get();
		builder.putVec4(c.ghibliClouds ? 1.0F : 0.0F, CUBE[Math.clamp(c.cloudPixel, 1, 8) - 1],
				0.02F + 0.048F * Math.clamp(c.cloudSoftness, 1, 10), Math.clamp(c.cloudBands, 2, 6));
		builder.putVec4(lightX, lightY, lightZ, daylight);
		// z = chance that a vanilla cloud cell starts a cloud, w = size scale.
		builder.putVec4(cellX, cellZ, 0.008F * Math.clamp(c.cloudAmount, 1, 10), 0.6F + 0.08F * Math.clamp(c.cloudSize, 1, 10));
		// y = bloom strength, read by the bloom post effect.
		builder.putVec4(Math.clamp(c.cloudGrid, 1, 8), c.bloom ? c.bloomStrength * 0.6F : 0.0F, 0.0F, 0.0F);
	}
}
