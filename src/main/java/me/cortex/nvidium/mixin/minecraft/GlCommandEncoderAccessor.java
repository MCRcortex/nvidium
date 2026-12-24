package me.cortex.nvidium.mixin.minecraft;

import com.mojang.renderpearl.backend.opengl.GlCommandEncoder;
import com.mojang.renderpearl.backend.opengl.GlRenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GlCommandEncoder.class)
public interface GlCommandEncoderAccessor {
    @Accessor("lastPipeline")
    void nvidium$setLastPipeline(GlRenderPipeline pipeline);
}
