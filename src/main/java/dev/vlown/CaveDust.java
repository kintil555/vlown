package dev.vlown;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/** Bright green motes drifting around cave vines that carry glow berries. */
public final class CaveDust {
	private static final Random RANDOM = new Random();
	private static final List<BlockPos> BERRIES = new ArrayList<>();
	private static ClientLevel lastLevel;
	private static int timer;

	private CaveDust() {
	}

	public static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level != lastLevel) {
			lastLevel = level;
			BERRIES.clear();
			timer = 0;
		}
		Config config = Config.get();
		if (!config.caveDust || level == null || minecraft.player == null || minecraft.isPaused()) {
			return;
		}
		if (timer-- <= 0) {
			timer = 40;
			scan(level, minecraft.player.blockPosition());
		}
		if (BERRIES.isEmpty()) {
			return;
		}
		TextureAtlasSprite sprite = minecraft.getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES)
				.getSprite(Identifier.withDefaultNamespace("generic_4"));
		// Motes live about 5 seconds, so this settles near amount * 25 around the player.
		for (int i = 0; i < config.caveDustAmount; i++) {
			if (RANDOM.nextFloat() >= 0.75F) {
				continue;
			}
			BlockPos source = BERRIES.get(RANDOM.nextInt(BERRIES.size()));
			double x = source.getX() + 0.5 + RANDOM.nextGaussian() * 2.0;
			double y = source.getY() + 1.0 - RANDOM.nextDouble() * 4.5;
			double z = source.getZ() + 0.5 + RANDOM.nextGaussian() * 2.0;
			if (level.getBlockState(BlockPos.containing(x, y, z)).isAir()) {
				minecraft.particleEngine.add(new Mote(level, x, y, z, sprite));
			}
		}
	}

	private static void scan(ClientLevel level, BlockPos center) {
		BERRIES.clear();
		for (BlockPos pos : BlockPos.betweenClosed(center.offset(-16, -10, -16), center.offset(16, 10, 16))) {
			BlockState state = level.getBlockState(pos);
			if ((state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT))
					&& state.getValue(BlockStateProperties.BERRIES)) {
				BERRIES.add(pos.immutable());
			}
		}
	}

	private static final class Mote extends SingleQuadParticle {
		private final float size;

		private Mote(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
			super(level, x, y, z, sprite);
			xd = (RANDOM.nextDouble() - 0.5) * 0.012;
			yd = (RANDOM.nextDouble() - 0.6) * 0.008;
			zd = (RANDOM.nextDouble() - 0.5) * 0.012;
			friction = 1.0F;
			gravity = 0.0F;
			lifetime = 70 + RANDOM.nextInt(60);
			size = 0.05F + RANDOM.nextFloat() * 0.045F;
			setColor(0.45F, 1.0F, 0.2F);
		}

		/** Grows in and shrinks out, so motes never pop. */
		@Override
		public float getQuadSize(float partialTick) {
			return size * (float) Math.sin(Math.PI * Math.min((age + partialTick) / lifetime, 1.0F));
		}

		/** Full bright: the motes shine in the dark. */
		@Override
		protected int getLightCoords(float partialTick) {
			return 15728880;
		}

		@Override
		public Layer getLayer() {
			return Layer.OPAQUE;
		}
	}
}
