package me.cortex.nvidium.gl;

import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlDevice;
import com.mojang.renderpearl.backend.opengl.GlSampler;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.backend.opengl.GlTexture;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import com.mojang.renderpearl.util.TextureViewAndSampler;
import me.cortex.nvidium.mixin.minecraft.FrontendRenderPassAccessor;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.opengl.GL32C;
import org.lwjgl.opengl.GL33C;

//Bridge to minecrafts opengl backend, since 26.4 the gl state cache is owned by the GlDevice instead of being static
public class MinecraftGl {
    private static GlDevice device;

    public static void setDevice(GlDevice glDevice) {
        device = glDevice;
    }

    public static GlStateManager state() {
        return device.stateManager();
    }

    //Sampler may be null, in which case the texture parameters are used (this is what renderpearl does for input attachments)
    public static void setTexture(GpuTextureView texView, int bindingPoint, @Nullable GpuSampler sampler) {
        GlStateManager state = state();
        GlTexture tex = (GlTexture) texView.texture();
        state._activeTexture(GL32C.GL_TEXTURE0 + bindingPoint);
        state._bindTexture(tex.glId());
        GL33C.glTexParameteri(GL32C.GL_TEXTURE_2D, GL32C.GL_TEXTURE_BASE_LEVEL, texView.baseMipLevel());
        GL33C.glTexParameteri(GL32C.GL_TEXTURE_2D, GL32C.GL_TEXTURE_MAX_LEVEL, texView.baseMipLevel() + texView.mipLevels() - 1);
        GL33C.glBindSampler(bindingPoint, sampler == null ? 0 : ((GlSampler) sampler).getId());
    }

    //Renderpearl only binds uniforms at draw time, so fetch what the game set on the render pass and bind it ourselves
    public static boolean hasUniform(FrontendRenderPass renderPass, String name) {
        return ((FrontendRenderPassAccessor) renderPass).nvidium$getUniforms().get(name) != null;
    }

    public static boolean setRenderPassTexture(FrontendRenderPass renderPass, String name, int bindingPoint) {
        Object uniform = ((FrontendRenderPassAccessor) renderPass).nvidium$getUniforms().get(name);
        if (uniform instanceof TextureViewAndSampler(GpuTextureView view, GpuSampler sampler)) {
            setTexture(view, bindingPoint, sampler);
            return true;
        } else if (uniform instanceof GpuTextureView view) {//Input attachment
            setTexture(view, bindingPoint, null);
            return true;
        }
        return false;
    }
}
