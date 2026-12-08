package me.cortex.nvidium.renderers;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import me.cortex.nvidium.gl.MinecraftGl;
import me.cortex.nvidium.gl.shader.Shader;
import me.cortex.nvidium.sodiumCompat.ShaderLoader;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;
import org.lwjgl.opengl.*;

import static me.cortex.nvidium.RenderPipeline.GL_DRAW_INDIRECT_ADDRESS_NV;
import static me.cortex.nvidium.gl.shader.ShaderType.*;
import static org.lwjgl.opengl.NVMeshShader.glMultiDrawMeshTasksIndirectNV;
import static org.lwjgl.opengl.NVVertexBufferUnifiedMemory.glBufferAddressRangeNV;

public class TemporalTerrainRasterizer extends Phase {
    private final Shader shader = Shader.make()
            .addSource(TASK, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/temporal_task.glsl")))
            .addSource(MESH, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/mesh.glsl")))
            .addSource(FRAGMENT, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/frag.frag"),
                    ShaderDefines.builder().define("ALPHA_CUTOUT", 0.5f)
            )).compile();

    public TemporalTerrainRasterizer() {
    }

    public void raster(TerrainRenderPass pass, FrontendRenderPass renderPass, int regionCount, long commandAddr, GpuSampler terrainSampler) {
        shader.bind();

        GpuTextureView blockTexture = pass.getAtlas();
        GpuTextureView lightTexture = Minecraft.getInstance().gameRenderer.lightmap();

        MinecraftGl.setTexture(blockTexture, BLOCK_TEXTURE_UNIT, terrainSampler);
        MinecraftGl.setTexture(lightTexture, LIGHT_TEXTURE_UNIT, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
        bindImprovedFogTextures(renderPass);

        glBufferAddressRangeNV(GL_DRAW_INDIRECT_ADDRESS_NV, 0, commandAddr, regionCount*8L);//Bind the command buffer
        timing.marker();
        glMultiDrawMeshTasksIndirectNV( 0, regionCount, 0);
        timing.marker();
        timing.tick();

        unbindSamplers(BLOCK_TEXTURE_UNIT, LIGHT_TEXTURE_UNIT, SKY_TEXTURE_UNIT, CLOUDS_TEXTURE_UNIT, CLOUDS_DEPTH_TEXTURE_UNIT);
    }

    public void delete() {
        super.delete();
        shader.delete();
    }
}
