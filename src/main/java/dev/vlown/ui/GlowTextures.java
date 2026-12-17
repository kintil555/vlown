package dev.vlown.ui;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;

/** The atlas textures a block is drawn with, over all its states. */
final class GlowTextures {
	private GlowTextures() {
	}

	static List<TextureAtlasSprite> of(Block block) {
		var models = Minecraft.getInstance().getModelManager();
		Set<TextureAtlasSprite> sprites = new LinkedHashSet<>();
		List<BlockStateModelPart> parts = new ArrayList<>();
		for (BlockState state : block.getStateDefinition().getPossibleStates()) {
			if (block instanceof LiquidBlock) {
				FluidModel fluid = models.getFluidStateModelSet().get(state.getFluidState());
				sprites.add(fluid.stillMaterial().sprite());
				sprites.add(fluid.flowingMaterial().sprite());
				continue;
			}
			BlockStateModel model = models.getBlockStateModelSet().get(state);
			parts.clear();
			model.collectParts(RandomSource.create(42L), parts);
			for (BlockStateModelPart part : parts) {
				add(sprites, part.getQuads(null));
				for (Direction direction : Direction.values()) {
					add(sprites, part.getQuads(direction));
				}
			}
		}
		return new ArrayList<>(sprites);
	}

	private static void add(Set<TextureAtlasSprite> sprites, List<BakedQuad> quads) {
		for (BakedQuad quad : quads) {
			sprites.add(quad.materialInfo().sprite());
		}
	}
}
