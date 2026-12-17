package dev.vlown.mixin;

import dev.vlown.Bloom;
import dev.vlown.MeshFlags;
import dev.vlown.Sway;
import dev.vlown.TreeAo;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelBlockRenderer.class)
abstract class ModelBlockRendererMixin {
	@Inject(method = "tesselateBlock", at = @At("HEAD"))
	private void vlown$begin(BlockQuadOutput output, float x, float y, float z, BlockAndTintGetter level, BlockPos pos,
			BlockState state, BlockStateModel model, long seed, CallbackInfo ci) {
		MeshFlags.CURRENT.get()[0] = Bloom.mark(state, Sway.flags(level, pos, state));
	}

	/** A block that glows is lit flat by vanilla; trees are made to look like that when their AO is off. */
	@Redirect(method = "tesselateBlock", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/world/level/block/state/BlockState;getLightEmission()I"))
	private int vlown$treeFlat(BlockState state) {
		return TreeAo.flat(state) ? 1 : state.getLightEmission();
	}

	@Inject(method = "tesselateBlock", at = @At("RETURN"))
	private void vlown$end(CallbackInfo ci) {
		MeshFlags.CURRENT.get()[0] = 0;
	}
}
