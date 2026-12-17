package dev.vlown.sodium.mixin;

import dev.vlown.Bloom;
import dev.vlown.MeshFlags;
import dev.vlown.Sway;
import dev.vlown.TreeAo;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.model.light.LightMode;
import net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext;
import net.caffeinemc.mods.sodium.client.render.model.MutableQuadViewImpl;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockRenderer.class, remap = false)
abstract class BlockRendererMixin extends AbstractBlockRenderContext {
	@Inject(method = "renderModel", at = @At("HEAD"))
	private void vlown$begin(BlockStateModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
		int[] current = MeshFlags.CURRENT.get();
		current[0] = Bloom.mark(state, Sway.flags(level, pos, state));
		current[1] = Float.floatToRawIntBits(origin.getY());
		current[2] = Float.floatToRawIntBits(origin.getX());
		current[3] = Float.floatToRawIntBits(origin.getZ());
	}

	/** Flat light for trees when their AO is off, also for quads that ask for smooth light themselves. */
	@Inject(method = "processQuad", at = @At("HEAD"))
	private void vlown$treeFlat(MutableQuadViewImpl quad, CallbackInfo ci) {
		if (TreeAo.flat(this.state)) {
			this.useAmbientOcclusion = false;
			this.defaultLightMode = LightMode.FLAT;
		}
	}

	@Inject(method = "renderModel", at = @At("RETURN"))
	private void vlown$end(CallbackInfo ci) {
		MeshFlags.CURRENT.get()[0] = 0;
	}
}
