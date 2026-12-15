package dev.vlown.mixin;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.world.level.block.UntintedParticleLeavesBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The vanilla falling leaf particle of leaves that are not tinted (cherry, pale oak). */
@Mixin(UntintedParticleLeavesBlock.class)
public interface UntintedParticleLeavesBlockAccessor {
	@Accessor("leafParticle")
	ParticleOptions vlown$leafParticle();
}
