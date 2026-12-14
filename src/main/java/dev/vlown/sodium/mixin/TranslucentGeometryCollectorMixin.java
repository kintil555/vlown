package dev.vlown.sodium.mixin;

import dev.vlown.sodium.FlaggedVertex;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadFacing;
import net.caffeinemc.mods.sodium.client.render.chunk.translucent_sorting.TranslucentGeometryCollector;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The collector copies translucent vertices before they are pushed, so they need the flags first. */
@Mixin(value = TranslucentGeometryCollector.class, remap = false)
abstract class TranslucentGeometryCollectorMixin {
	@Inject(method = "appendQuad", at = @At("HEAD"))
	private void vlown$stamp(ChunkVertexEncoder.Vertex[] vertices, ModelQuadFacing facing, int packedNormal,
			CallbackInfoReturnable<Boolean> cir) {
		FlaggedVertex.stamp(vertices);
	}
}
