package dev.vlown.mixin;

import java.util.Optional;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Lets a post effect target give a size of 1 to 8 as a divisor of the screen size instead of a pixel size, so the bloom
 * blur can run at half and quarter resolution at any window size. Vanilla chains never use sizes that small.
 */
@Mixin(PostChain.class)
public abstract class PostChainMixin {
	@Redirect(method = "addToFrame", at = @At(value = "INVOKE",
			target = "Ljava/util/Optional;orElse(Ljava/lang/Object;)Ljava/lang/Object;"))
	private static Object vlown$targetSize(Optional<Integer> size, Object screen) {
		if (size.isPresent() && size.get() <= 8) {
			return Math.max(1, (Integer) screen / size.get());
		}
		return size.orElse((Integer) screen);
	}
}
