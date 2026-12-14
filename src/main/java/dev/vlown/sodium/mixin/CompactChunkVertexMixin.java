package dev.vlown.sodium.mixin;

import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import dev.vlown.sodium.FlaggedVertex;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.impl.CompactChunkVertex;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Appends a 4 byte attribute with the Vlown flags to every Sodium terrain vertex. */
@Mixin(value = CompactChunkVertex.class, remap = false)
abstract class CompactChunkVertexMixin {
	@Unique
	private static final int VLOWN_OLD_STRIDE = CompactChunkVertex.STRIDE;
	@Unique
	private static final int VLOWN_STRIDE = VLOWN_OLD_STRIDE + 4;

	@Redirect(method = "<clinit>", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/VertexFormat$Builder;build()Lcom/mojang/blaze3d/vertex/VertexFormat;"))
	private static VertexFormat vlown$addAttribute(VertexFormat.Builder builder) {
		return builder.addAttribute("a_Vlown", GpuFormat.R32_UINT).build();
	}

	@Inject(method = "getEncoder", at = @At("RETURN"), cancellable = true)
	private void vlown$wrapEncoder(CallbackInfoReturnable<ChunkVertexEncoder> cir) {
		ChunkVertexEncoder original = cir.getReturnValue();
		cir.setReturnValue((pointer, materialBits, vertices, section) -> {
			original.write(pointer, materialBits, vertices, section);
			// Sodium wrote four tightly packed vertices. Spread them out from the last one down,
			// highest word first, so no source word is overwritten before it is read.
			for (int i = 3; i >= 0; i--) {
				long from = pointer + (long) i * VLOWN_OLD_STRIDE;
				long to = pointer + (long) i * VLOWN_STRIDE;
				for (int offset = VLOWN_OLD_STRIDE - 4; offset >= 0; offset -= 4) {
					MemoryUtil.memPutInt(to + offset, MemoryUtil.memGetInt(from + offset));
				}
				MemoryUtil.memPutInt(to + VLOWN_OLD_STRIDE, ((FlaggedVertex) vertices[i]).vlown$flags());
			}
			return pointer + 4L * VLOWN_STRIDE;
		});
	}
}
