package dev.vlown.sodium.mixin;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import dev.vlown.VlownClient;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.SodiumTerrainPipelines;
import net.minecraft.client.renderer.BindGroupLayouts;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Points Sodium's terrain pipelines at our copies of its shaders. */
@Mixin(value = SodiumTerrainPipelines.class, remap = false)
abstract class SodiumTerrainPipelinesMixin {
	@Redirect(method = "createShader", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/resources/Identifier;fromNamespaceAndPath(Ljava/lang/String;Ljava/lang/String;)Lnet/minecraft/resources/Identifier;"))
	private static Identifier vlown$shader(String namespace, String path) {
		return path.equals("blocks/block_layer_opaque")
				? VlownClient.id("blocks/sodium_terrain")
				: Identifier.fromNamespaceAndPath(namespace, path);
	}

	/** The effects need the vanilla camera position and game time. */
	@Redirect(method = "createShader", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;build()Lcom/mojang/blaze3d/pipeline/RenderPipeline;"))
	private static RenderPipeline vlown$globals(RenderPipeline.Builder builder) {
		return builder.withBindGroupLayout(BindGroupLayouts.GLOBALS).build();
	}
}
