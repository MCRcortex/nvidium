package me.cortex.nvidium.renderers;

import com.mojang.renderpearl.frontend.FrontendRenderPass;
import me.cortex.nvidium.gl.MinecraftGl;
import me.cortex.nvidium.util.GPUTiming;
import org.lwjgl.opengl.GL33C;

public abstract class Phase {
    //Texture units used by terrain/frag.frag
    public static final int BLOCK_TEXTURE_UNIT = 0;
    public static final int LIGHT_TEXTURE_UNIT = 1;
    public static final int SKY_TEXTURE_UNIT = 5;
    public static final int CLOUDS_TEXTURE_UNIT = 6;
    public static final int CLOUDS_DEPTH_TEXTURE_UNIT = 7;
    public static final int WATER_MASK_TEXTURE_UNIT = 8;

    GPUTiming timing = new GPUTiming();

    public void delete() {
        timing.free();
    }

    public GPUTiming getTiming() {
        return timing;
    }

    //Binds the textures the game provides for improved fog (terrain fades into the sky/clouds instead of a flat colour)
    static void bindImprovedFogTextures(FrontendRenderPass renderPass) {
        if (MinecraftGl.setRenderPassTexture(renderPass, "SkySampler", SKY_TEXTURE_UNIT)) {
            MinecraftGl.setRenderPassTexture(renderPass, "CloudsSampler", CLOUDS_TEXTURE_UNIT);
            MinecraftGl.setRenderPassTexture(renderPass, "CloudsDepthSampler", CLOUDS_DEPTH_TEXTURE_UNIT);
        }
    }

    static void unbindSamplers(int... units) {
        for (int unit : units) {
            GL33C.glBindSampler(unit, 0);
        }
    }
}
