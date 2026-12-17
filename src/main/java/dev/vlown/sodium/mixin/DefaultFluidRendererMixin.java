package dev.vlown.sodium.mixin;

import dev.vlown.Bloom;
import dev.vlown.MeshFlags;
import net.caffeinemc.mods.sodium.client.model.color.ColorProvider;
import net.caffeinemc.mods.sodium.client.model.light.LightPipeline;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadView;
import net.caffeinemc.mods.sodium.client.model.quad.ModelQuadViewMutable;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.buffers.ChunkModelBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.DefaultFluidRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector;
import net.caffeinemc.mods.sodium.client.world.LevelSlice;
import net.minecraft.client.renderer.block.FluidModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = DefaultFluidRenderer.class, remap = false)
abstract class DefaultFluidRendererMixin {
	/** Flags of the water block being meshed (one renderer per build thread). */
	@Unique
	private int vlown$water;
	@Unique
	private boolean vlown$up;

	@Inject(method = "render", at = @At("HEAD"))
	private void vlown$begin(LevelSlice level, BlockState blockState, FluidState fluidState, BlockPos blockPos,
			BlockPos offset, TranslucentGeometryCollector collector, ChunkModelBuilder meshBuilder, Material material,
			ColorProvider<FluidState> colorProvider, FluidModel model, CallbackInfo ci) {
		vlown$water = fluidState.is(FluidTags.WATER) ? MeshFlags.water(MeshFlags.shoreNeighbors(level, blockPos),
				MeshFlags.flowCode(fluidState.getFlow(level, blockPos)))
				: fluidState.is(FluidTags.LAVA) ? Bloom.mark(blockState, 0) : 0;
	}

	@Inject(method = "updateQuad", at = @At("HEAD"))
	private void vlown$direction(ModelQuadViewMutable quad, LevelSlice level, BlockPos pos, LightPipeline lighter,
			Direction direction, ModelQuadFacing facing, float brightness, ColorProvider<FluidState> colorProvider,
			FluidState fluidState, CallbackInfo ci) {
		vlown$up = direction == Direction.UP;
	}

	@Inject(method = "writeQuad", at = @At("HEAD"))
	private void vlown$markTopFace(ChunkModelBuilder builder, TranslucentGeometryCollector collector, Material material,
			BlockPos offset, ModelQuadView quad, ModelQuadFacing facing, boolean flip, CallbackInfo ci) {
		// Same faces as the vanilla path: the top face, not its back side.
		MeshFlags.CURRENT.get()[0] = (vlown$water & 3) == 0 || vlown$up && !flip ? vlown$water : 0;
	}

	@Inject(method = "writeQuad", at = @At("RETURN"))
	private void vlown$end(CallbackInfo ci) {
		MeshFlags.CURRENT.get()[0] = 0;
	}
}
