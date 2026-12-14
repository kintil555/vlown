package dev.vlown.sodium.mixin;

import dev.vlown.sodium.FlaggedVertex;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ChunkVertexEncoder.Vertex.class, remap = false)
abstract class VertexMixin implements FlaggedVertex {
	@Unique
	private int vlown$flags;

	@Override
	public int vlown$flags() {
		return vlown$flags;
	}

	@Override
	public void vlown$flags(int flags) {
		vlown$flags = flags;
	}

	@Inject(method = "copyVertexTo", at = @At("TAIL"))
	private static void vlown$copy(ChunkVertexEncoder.Vertex from, ChunkVertexEncoder.Vertex to, CallbackInfo ci) {
		((FlaggedVertex) to).vlown$flags(((FlaggedVertex) from).vlown$flags());
	}
}
