package me.cortex.nvidium.mixin.sodium;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import me.cortex.nvidium.gl.MinecraftGl;
import net.caffeinemc.mods.sodium.client.world.LevelRendererExtension;
import net.minecraft.client.Minecraft;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import me.cortex.nvidium.Nvidium;
import me.cortex.nvidium.NvidiumWorldRenderer;
import me.cortex.nvidium.mixin.minecraft.FrontendCommandEncoderAccessor;
import me.cortex.nvidium.mixin.minecraft.GlCommandEncoderAccessor;
import me.cortex.nvidium.sodiumCompat.INvidiumWorldRendererGetter;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.Viewport;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.minecraft.client.Camera;
import net.minecraft.client.renderer.oit.OitStage;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL33C;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SodiumWorldRenderer.class, remap = false)
public abstract class MixinSodiumWorldRenderer implements INvidiumWorldRendererGetter {
    @Shadow
    private RenderSectionManager renderSectionManager;
    @Unique
    private Viewport viewport;

    @Override
    public NvidiumWorldRenderer getRenderer() {
        if (Nvidium.IS_ENABLED) {
            return ((INvidiumWorldRendererGetter) renderSectionManager).getRenderer();
        } else {
            return null;
        }
    }

    @Inject(method = "setupTerrain", at = @At(value = "HEAD"))
    public void trackViewport(Camera camera, Viewport viewport, FogParameters fogParameters, boolean spectator, boolean updateChunksImmediately, Matrix4f cullMatrix, CallbackInfo ci) {
        this.viewport = viewport;
    }

    @Inject(method = "renderLayer", at = @At(value = "HEAD"), cancellable = true)
    public void renderLayer(ChunkRenderMatrices matrices, TerrainRenderPass pass, double x, double y, double z, FogParameters fogParameters, RenderPass renderPass, OitStage stage, boolean useWaterMask, CallbackInfo ci) {
        if (Nvidium.IS_ENABLED) {
            ci.cancel();
            if (pass == DefaultTerrainRenderPasses.CUTOUT) // Early exit, cutout will be rendered with SOLID
                return;

            // Invalidate lastPipeline so renderpearl rebinds its program and pipeline state after us
            ((GlCommandEncoderAccessor)
                    ((FrontendCommandEncoderAccessor) RenderSystem.getDevice().createCommandEncoder())
                            .nvidium$getBackend())
                    .nvidium$setLastPipeline(null);

            GpuSampler terrainSampler = ((LevelRendererExtension) Minecraft.getInstance().levelRenderer).sodium$getTerrainSampler();

            GlStateManager state = MinecraftGl.state();
            state._disableScissorTest();
            state._enableCull();
            state._enableDepthTest();
            state._disablePolygonOffset();
            state._depthFunc(GL33C.GL_GEQUAL); // reverse-Z
            state._colorMask(15); // All colour targets, pipelines mask out the ones they dont use
            state._depthMask(true);

            if (pass == DefaultTerrainRenderPasses.SOLID) {
                state._disableBlend(0);
                this.getRenderer().renderFrame(pass, (FrontendRenderPass) renderPass, viewport, fogParameters, matrices, x, y, z, terrainSampler, useWaterMask);
            } else if (pass == DefaultTerrainRenderPasses.TRANSLUCENT) {
                this.getRenderer().renderTranslucent(pass, (FrontendRenderPass) renderPass, terrainSampler, stage, useWaterMask);
            }
        }
    }
}
