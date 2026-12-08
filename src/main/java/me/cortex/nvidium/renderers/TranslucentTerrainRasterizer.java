package me.cortex.nvidium.renderers;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.opengl.GlStateManager;
import com.mojang.renderpearl.frontend.FrontendRenderPass;
import me.cortex.nvidium.gl.shader.Shader;
import me.cortex.nvidium.gl.MinecraftGl;
import me.cortex.nvidium.sodiumCompat.ShaderLoader;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.resources.Identifier;
import org.lwjgl.opengl.*;

import static me.cortex.nvidium.RenderPipeline.GL_DRAW_INDIRECT_ADDRESS_NV;
import static me.cortex.nvidium.gl.shader.ShaderType.*;
import static org.lwjgl.opengl.NVMeshShader.glMultiDrawMeshTasksIndirectNV;
import static org.lwjgl.opengl.NVVertexBufferUnifiedMemory.glBufferAddressRangeNV;

public class TranslucentTerrainRasterizer extends Phase {
    private final Shader shader = Shader.make()
            .addSource(TASK, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/task.glsl")))
            .addSource(MESH, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/mesh.glsl")))
            .addSource(FRAGMENT, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/frag.frag"),
                    ShaderDefines.builder()
                            .define("TRANSLUCENT_PASS")
                            .define("ALPHA_CUTOUT", 0.01f)
            ))
            .compile();

    private final Shader[] oitShaders = new Shader[] {
            Shader.make()
                    .addSource(TASK, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/task.glsl")))
                    .addSource(MESH, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/mesh.glsl")))
                    .addSource(FRAGMENT, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/frag.frag"),
                            ShaderDefines.builder()
                                    .define("TRANSLUCENT_PASS")
                                    .define("ALPHA_CUTOUT", 0.01f)
                                    .define("OIT")
                                    .define("OIT_NUMBER_OF_DEPTH_BINS", LevelRenderer.OIT_NUMBER_OF_DEPTH_BINS)
                                    .define("OIT_TRANSMITTANCE_TARGET_COUNT", LevelRenderer.OIT_TRANSMITTANCE_TARGET_COUNT)
                                    .define("OIT_ALPHA_ONLY")
                                    .define("OIT_DEPTH_BOUNDS")
                    ))
                    .compile(),
            Shader.make()
                    .addSource(TASK, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/task.glsl")))
                    .addSource(MESH, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/mesh.glsl")))
                    .addSource(FRAGMENT, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/frag.frag"),
                            ShaderDefines.builder()
                                    .define("TRANSLUCENT_PASS")
                                    .define("ALPHA_CUTOUT", 0.01f)
                                    .define("OIT")
                                    .define("OIT_NUMBER_OF_DEPTH_BINS", LevelRenderer.OIT_NUMBER_OF_DEPTH_BINS)
                                    .define("OIT_TRANSMITTANCE_TARGET_COUNT", LevelRenderer.OIT_TRANSMITTANCE_TARGET_COUNT)
                                    .define("OIT_ALPHA_ONLY")
                                    .define("OIT_TRANSMITTANCE")
                    ))
                    .compile(),
            Shader.make()
                    .addSource(TASK, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/task.glsl")))
                    .addSource(MESH, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/translucent/mesh.glsl")))
                    .addSource(FRAGMENT, ShaderLoader.parse(Identifier.fromNamespaceAndPath("nvidium", "terrain/frag.frag"),
                            ShaderDefines.builder()
                                    .define("TRANSLUCENT_PASS")
                                    .define("ALPHA_CUTOUT", 0.01f)
                                    .define("OIT")
                                    .define("OIT_NUMBER_OF_DEPTH_BINS", LevelRenderer.OIT_NUMBER_OF_DEPTH_BINS)
                                    .define("OIT_TRANSMITTANCE_TARGET_COUNT", LevelRenderer.OIT_TRANSMITTANCE_TARGET_COUNT)
                                    .define("OIT_ACCUMULATE")
                    ))
                    .compile()
    };

    public TranslucentTerrainRasterizer() {
    }

    //The oit targets are input attachments of the render pass, renderpearl only binds them at draw time so we need to do it
    private static void linkRenderpearlSampler(FrontendRenderPass renderPass, int programId, String name, int bindingPoint) {
        if (!MinecraftGl.setRenderPassTexture(renderPass, name, bindingPoint)) {
            throw new IllegalStateException("Render pass is missing texture " + name);
        }

        int location = GL20C.glGetUniformLocation(programId, name);
        GL41C.glProgramUniform1i(programId, location, bindingPoint);
    }

    //Translucency is rendered in a very cursed and incorrect way
    // it hijacks the unassigned indirect command dispatch and uses that to dispatch the translucent chunks as well
    public void raster(TerrainRenderPass pass, FrontendRenderPass renderPass, int regionCount, long commandAddr, GpuSampler terrainSampler, OitStage stage, boolean hasWaterMask) {
        GlStateManager state = MinecraftGl.state();
        GpuTextureView blockTexture = pass.getAtlas();
        GpuTextureView lightTexture = Minecraft.getInstance().gameRenderer.lightmap();

        MinecraftGl.setTexture(blockTexture, BLOCK_TEXTURE_UNIT, terrainSampler);
        if (hasWaterMask) {
            MinecraftGl.setRenderPassTexture(renderPass, "WaterMaskSampler", WATER_MASK_TEXTURE_UNIT);
        }

        if (stage == null) { // Traditional translucency
            shader.bind();
            state._enableBlend(0);
            state._blendFuncSeparate(GL33C.GL_SRC_ALPHA, GL33C.GL_ONE_MINUS_SRC_ALPHA, GL33C.GL_ONE, GL33C.GL_ONE_MINUS_SRC_ALPHA);
            state._blendEquationSeparate(GL33C.GL_FUNC_ADD, GL33C.GL_FUNC_ADD);
            MinecraftGl.setTexture(lightTexture, LIGHT_TEXTURE_UNIT, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
            bindImprovedFogTextures(renderPass);
        } else { // Oit stuffs, we need to fetch all the uniforms from traditional FrontendRenderPass and bind them, because renderpearl only bind at draw time
            Shader oitShader = oitShaders[stage.ordinal()];
            oitShader.bind();
            state._depthMask(false);

            switch (stage) {
                case OitStage.DEPTH_BOUNDS:
                    state._enableBlend(0);
                    state._blendFuncSeparate(GL33C.GL_ONE, GL33C.GL_ONE, GL33C.GL_ONE, GL33C.GL_ONE);
                    state._blendEquationSeparate(GL14C.GL_MAX, GL14C.GL_MAX);
                    break;
                case OitStage.TRANSMITTANCE:
                    for (int i = 0; i < LevelRenderer.OIT_TRANSMITTANCE_TARGET_COUNT; i++) {
                        state._enableBlend(i);
                    }
                    state._blendFuncSeparate(GL33C.GL_ONE, GL33C.GL_ONE, GL33C.GL_ONE, GL33C.GL_ONE);
                    state._blendEquationSeparate(GL33C.GL_FUNC_ADD, GL33C.GL_FUNC_ADD);

                    linkRenderpearlSampler(renderPass, oitShader.getId(), "DepthBoundsSampler", 2);
                    break;

                case OitStage.ACCUMULATE:
                    state._enableBlend(0);
                    state._blendFuncSeparate(GL33C.GL_ONE, GL33C.GL_ONE, GL33C.GL_ONE, GL33C.GL_ONE);
                    state._blendEquationSeparate(GL33C.GL_FUNC_ADD, GL33C.GL_FUNC_ADD);

                    MinecraftGl.setTexture(lightTexture, LIGHT_TEXTURE_UNIT, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR));
                    bindImprovedFogTextures(renderPass);

                    linkRenderpearlSampler(renderPass, oitShader.getId(), "DepthBoundsSampler", 2);
                    for (int i = 0; i < LevelRenderer.OIT_TRANSMITTANCE_TARGET_COUNT; i++) {
                        linkRenderpearlSampler(renderPass, oitShader.getId(), "Bins" + i, 3 + i);
                    }
                    break;
            }
        }

        //the +8*6 is to offset to the unassigned dispatch
        glBufferAddressRangeNV(GL_DRAW_INDIRECT_ADDRESS_NV, 0, commandAddr, regionCount*8L);//Bind the command buffer
        timing.marker();
        glMultiDrawMeshTasksIndirectNV( 0, regionCount, 0);
        timing.marker();
        timing.tick();
        unbindSamplers(BLOCK_TEXTURE_UNIT, LIGHT_TEXTURE_UNIT, SKY_TEXTURE_UNIT, CLOUDS_TEXTURE_UNIT, CLOUDS_DEPTH_TEXTURE_UNIT, WATER_MASK_TEXTURE_UNIT);
    }

    public void delete() {
        super.delete();
        shader.delete();
        for (var s : oitShaders) {
            s.delete();
        }
    }
}
