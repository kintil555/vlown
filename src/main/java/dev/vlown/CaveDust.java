package dev.vlown;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;

/**
 * Cave ground fog. Flat, soft quads lie on the floor of every cave the player is in, stacked at slightly different
 * heights so they read as a low layer of fog, tinted by the cave biome. They do not fall and do not drop: they hang
 * on the floor, drift very slowly and fade in and out.
 */
public final class CaveDust {
	private static final Random RANDOM = new Random();
	private static final int SCAN_XZ = 14;
	private static final int SCAN_Y = 7;
	private static final int MAX_FLOORS = 6000;
	private static final int PATCHES_PER_AMOUNT = 9;
	private static final int SPAWNS_PER_TICK = 2;
	private static final List<BlockPos> FLOORS = new ArrayList<>();
	private static ClientLevel lastLevel;
	private static int timer;
	private static int live;

	private CaveDust() {
	}

	public static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level != lastLevel) {
			lastLevel = level;
			FLOORS.clear();
			timer = 0;
			live = 0;
		}
		Config config = Config.get();
		if (!config.caveDust || level == null || minecraft.player == null || minecraft.isPaused()) {
			return;
		}
		if (timer-- <= 0) {
			timer = 30;
			scan(level, minecraft.player.blockPosition());
		}
		if (FLOORS.isEmpty()) {
			return;
		}
		int target = config.caveDustAmount * PATCHES_PER_AMOUNT;
		TextureAtlasSprite sprite = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES)
				.getSprite(Identifier.withDefaultNamespace("big_smoke_0"));
		for (int i = 0; i < SPAWNS_PER_TICK && live < target; i++) {
			BlockPos floor = FLOORS.get(RANDOM.nextInt(FLOORS.size()));
			float[] tint = tint(level, floor);
			double x = floor.getX() + RANDOM.nextDouble();
			double y = floor.getY() + 0.06 + RANDOM.nextDouble() * 0.55;
			double z = floor.getZ() + RANDOM.nextDouble();
			minecraft.particleEngine.add(new Patch(level, x, y, z, sprite, tint));
		}
	}

	/** Collects the air blocks that lie on a solid floor and have no sky above them: the floors of caves. */
	private static void scan(ClientLevel level, BlockPos center) {
		FLOORS.clear();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockPos.MutableBlockPos below = new BlockPos.MutableBlockPos();
		for (int dx = -SCAN_XZ; dx <= SCAN_XZ; dx++) {
			for (int dz = -SCAN_XZ; dz <= SCAN_XZ; dz++) {
				for (int dy = -SCAN_Y; dy <= SCAN_Y; dy++) {
					pos.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
					if (!level.hasChunkAt(pos) || !level.getBlockState(pos).isAir()) {
						continue;
					}
					below.set(pos.getX(), pos.getY() - 1, pos.getZ());
					BlockState floor = level.getBlockState(below);
					if (!floor.isFaceSturdy(level, below, Direction.UP)) {
						continue;
					}
					if (level.getBrightness(LightLayer.SKY, pos) > 7 || level.canSeeSky(pos)) {
						continue;
					}
					if (FLOORS.size() < MAX_FLOORS) {
						FLOORS.add(pos.immutable());
					}
				}
			}
		}
	}

	/** Fog colour per cave biome. Any other underground place gets a neutral cool grey. */
	private static float[] tint(ClientLevel level, BlockPos pos) {
		String path = level.getBiome(pos).unwrapKey().map(key -> key.identifier().getPath()).orElse("");
		return switch (path) {
			case "lush_caves" -> new float[] {0.55F, 1.00F, 0.55F};
			case "dripstone_caves" -> new float[] {0.90F, 0.74F, 0.58F};
			case "deep_dark" -> new float[] {0.30F, 0.80F, 0.90F};
			case "ice_caves" -> new float[] {0.72F, 0.90F, 1.00F};
			case "sulfur_caves" -> new float[] {1.00F, 0.93F, 0.35F};
			default -> new float[] {0.72F, 0.78F, 0.85F};
		};
	}

	private static final class Patch extends SingleQuadParticle {
		private final float size;
		private final float peak;
		private final float spin;

		private Patch(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, float[] tint) {
			super(level, x, y, z, sprite);
			xd = (RANDOM.nextDouble() - 0.5) * 0.004;
			yd = 0.0;
			zd = (RANDOM.nextDouble() - 0.5) * 0.004;
			friction = 1.0F;
			gravity = 0.0F;
			hasPhysics = false;
			lifetime = 220 + RANDOM.nextInt(180);
			size = 1.1F + RANDOM.nextFloat() * 1.0F;
			peak = 0.10F + RANDOM.nextFloat() * 0.07F;
			spin = RANDOM.nextFloat() * (float) (Math.PI * 2.0);
			uvFlip = UvFlip.random(random);
			setColor(tint[0], tint[1], tint[2]);
			setAlpha(0.0F);
			live++;
		}

		@Override
		public void tick() {
			super.tick();
			// Fades in and out so patches never pop.
			float t = Math.min(age / (float) lifetime, 1.0F);
			setAlpha(peak * (float) Math.sin(Math.PI * t));
		}

		@Override
		public void remove() {
			if (!removed) {
				live--;
			}
			super.remove();
		}

		@Override
		public float getQuadSize(float partialTick) {
			return size;
		}

		/** Lies flat on the floor instead of facing the camera. */
		@Override
		public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
			Quaternionf rotation = new Quaternionf().rotateX(-(float) (Math.PI / 2.0)).rotateZ(spin);
			extractRotatedQuad(state, camera, rotation, partialTick);
		}

		/** The fog stays visible in the dark, like a faint glow, but still follows the light of the cave. */
		@Override
		protected int getLightCoords(float partialTick) {
			int base = super.getLightCoords(partialTick);
			int block = Math.max((base >> 4) & 15, 7);
			int sky = (base >> 20) & 15;
			return (sky << 20) | (block << 4);
		}

		@Override
		protected Layer getLayer() {
			return Layer.TRANSLUCENT;
		}
	}
}
