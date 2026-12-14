package dev.vlown.mixin;

import dev.vlown.MeshFlags;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.FluidRenderer;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(FluidRenderer.class)
abstract class FluidRendererMixin {
	/** Sides N, S, W, E then corners NW, NE, SW, SE; the bit order matches terrain.fsh. */
	private static final int[][] VLOWN_NEIGHBORS = {
			{0, -1}, {0, 1}, {-1, 0}, {1, 0}, {-1, -1}, {1, -1}, {-1, 1}, {1, 1}
	};

	/** Flags of the water block being meshed by this renderer (one renderer per build task). */
	private int vlown$water;

	@Inject(method = "tesselate", at = @At("HEAD"))
	private void vlown$begin(BlockAndTintGetter level, BlockPos pos, FluidRenderer.Output output, BlockState state,
			FluidState fluid, CallbackInfo ci) {
		vlown$water = 0;
		if (!fluid.is(FluidTags.WATER)) {
			return;
		}
		int mask = 0;
		BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();
		for (int i = 0; i < VLOWN_NEIGHBORS.length; i++) {
			neighbor.setWithOffset(pos, VLOWN_NEIGHBORS[i][0], 0, VLOWN_NEIGHBORS[i][1]);
			BlockState other = level.getBlockState(neighbor);
			if (!other.getFluidState().is(FluidTags.WATER) && !other.getCollisionShape(level, neighbor).isEmpty()) {
				mask |= 1 << i;
			}
		}
		vlown$water = MeshFlags.water(mask);
	}

	@Redirect(method = "addFace", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/block/FluidRenderer$Output;put(Lnet/minecraft/client/renderer/chunk/ChunkSectionLayer;FFFLnet/minecraft/client/resources/model/geometry/BakedQuad;III)V"))
	private void vlown$markTopFace(FluidRenderer.Output output, ChunkSectionLayer layer,
			float x, float y, float z, BakedQuad quad, int color, int brightness, int lightCoords) {
		int[] current = MeshFlags.CURRENT.get();
		current[0] = quad.direction() == Direction.UP ? vlown$water : 0;
		output.put(layer, x, y, z, quad, color, brightness, lightCoords);
		current[0] = 0;
	}
}
