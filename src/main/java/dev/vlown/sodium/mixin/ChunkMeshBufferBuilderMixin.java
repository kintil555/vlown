package dev.vlown.sodium.mixin;

import dev.vlown.sodium.FlaggedVertex;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkMeshBufferBuilder.class, remap = false)
abstract class ChunkMeshBufferBuilderMixin {
	@Inject(method = "push([Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V", at = @At("HEAD"))
	private void vlown$stamp(ChunkVertexEncoder.Vertex[] vertices, int materialBits, CallbackInfo ci) {
		FlaggedVertex.stamp(vertices);
	}
}
