package dev.vlown.sodium.mixin;

import dev.vlown.MeshFlags;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = BlockRenderer.class, remap = false)
abstract class BlockRendererMixin {
	@Inject(method = "renderModel", at = @At("HEAD"))
	private void vlown$begin(BlockStateModel model, BlockState state, BlockPos pos, BlockPos origin, CallbackInfo ci) {
		MeshFlags.CURRENT.get()[0] = state.getBlock() instanceof LeavesBlock ? MeshFlags.leaves() : 0;
	}

	@Inject(method = "renderModel", at = @At("RETURN"))
	private void vlown$end(CallbackInfo ci) {
		MeshFlags.CURRENT.get()[0] = 0;
	}
}
