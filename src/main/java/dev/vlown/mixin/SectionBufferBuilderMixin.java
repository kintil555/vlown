package dev.vlown.mixin;

import com.mojang.blaze3d.vertex.SectionBufferBuilder;
import dev.vlown.MeshFlags;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(SectionBufferBuilder.class)
abstract class SectionBufferBuilderMixin {
	/** The first int of a face is the packed position; its top byte and the byte after it are unused by vanilla. */
	@Redirect(
			method = "addQuad(Lnet/minecraft/client/resources/model/geometry/BakedQuad;FFFIIJ)V",
			at = @At(value = "INVOKE", target = "Lorg/lwjgl/system/MemoryUtil;memPutInt(JI)V", ordinal = 0, remap = false))
	private void vlown$writeFlags(long pointer, int packedPosition) {
		int flags = MeshFlags.CURRENT.get()[0];
		MemoryUtil.memPutInt(pointer, packedPosition | (flags & 0xFF) << 24);
		// Always written: the reserved memory is not zeroed.
		MemoryUtil.memPutByte(pointer + 4L, (byte) (flags >> 8));
	}
}
