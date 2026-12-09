package me.flashyreese.mods.nuit_interop.fabricskyboxes;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import me.flashyreese.mods.nuit.components.Blend;
import me.flashyreese.mods.nuit.components.Texture;
import me.flashyreese.mods.nuit.components.UVRange;
import me.flashyreese.mods.nuit.render.NuitRenderBackend;
import me.flashyreese.mods.nuit.render.NuitRenderPipelines;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector4f;

public final class LegacyFsbRenderer {
    private LegacyFsbRenderer() {
    }

    public static RenderPipeline texturedPipeline(BlendFunction blendFunction) {
        return NuitRenderPipelines.texturedSkybox(blendFunction);
    }

    public static RenderPipeline monoPipeline(BlendFunction blendFunction) {
        return NuitRenderPipelines.monoColorSkybox(blendFunction);
    }

    public static GpuBufferSlice dynamicTransforms(Matrix4f modelViewMatrix, Blend blend, float alpha) {
        Vector4f colorModifier = blend.getColorModifier(alpha);
        return NuitRenderBackend.createDynamicTransforms(modelViewMatrix, colorModifier);
    }

    public static ByteBufferBuilder byteBufferBuilder(RenderPipeline pipeline, int vertexCount) {
        return NuitRenderPipelines.byteBufferBuilder(pipeline, vertexCount);
    }

    public static BufferBuilder bufferBuilder(ByteBufferBuilder byteBufferBuilder, RenderPipeline pipeline) {
        return NuitRenderPipelines.bufferBuilder(byteBufferBuilder, pipeline);
    }

    public static void drawTexturedMesh(RenderPipeline pipeline, MeshData meshData, GpuBufferSlice dynamicTransforms, Identifier textureId) {
        GpuTextureView textureView;
        GpuSampler sampler;
        try {
            TextureHandle texture = Minecraft.getInstance().getTextureManager().getTexture(textureId);
            textureView = texture.textureView();
            sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
        } catch (Throwable throwable) {
            try {
                meshData.close();
            } catch (Throwable suppressed) {
                throwable.addSuppressed(suppressed);
            }
            throw throwable;
        }

        NuitRenderBackend.draw(pipeline, meshData, dynamicTransforms, pass -> pass.setUniform("Sampler0", textureView, sampler));
    }

    static void drawTexturedQuad(RenderPipeline pipeline, GpuBufferSlice dynamicTransforms, Matrix4f matrix4f, Texture texture) {
        drawTexturedQuad(pipeline, dynamicTransforms, matrix4f, texture.getTextureId(), texture.getUvRange());
    }

    static void drawTexturedQuad(RenderPipeline pipeline, GpuBufferSlice dynamicTransforms, Matrix4f matrix4f, Identifier textureId, UVRange uvRange) {
        try (ByteBufferBuilder byteBufferBuilder = byteBufferBuilder(pipeline, 4)) {
            BufferBuilder builder = bufferBuilder(byteBufferBuilder, pipeline);
            builder.addVertex(matrix4f, -100.0F, -100.0F, -100.0F).setUv(uvRange.minU(), uvRange.minV());
            builder.addVertex(matrix4f, -100.0F, -100.0F, 100.0F).setUv(uvRange.minU(), uvRange.maxV());
            builder.addVertex(matrix4f, 100.0F, -100.0F, 100.0F).setUv(uvRange.maxU(), uvRange.maxV());
            builder.addVertex(matrix4f, 100.0F, -100.0F, -100.0F).setUv(uvRange.maxU(), uvRange.minV());

            drawTexturedMesh(pipeline, builder.buildOrThrow(), dynamicTransforms, textureId);
        }
    }

    public static void drawCelestialQuad(RenderPipeline pipeline, GpuBufferSlice dynamicTransforms, Identifier textureId, float size, float y, UVRange uvRange) {
        try (ByteBufferBuilder byteBufferBuilder = byteBufferBuilder(pipeline, 4)) {
            BufferBuilder builder = bufferBuilder(byteBufferBuilder, pipeline);
            builder.addVertex(-size, y, -size).setUv(uvRange.minU(), uvRange.minV());
            builder.addVertex(size, y, -size).setUv(uvRange.maxU(), uvRange.minV());
            builder.addVertex(size, y, size).setUv(uvRange.maxU(), uvRange.maxV());
            builder.addVertex(-size, y, size).setUv(uvRange.minU(), uvRange.maxV());
            drawTexturedMesh(pipeline, builder.buildOrThrow(), dynamicTransforms, textureId);
        }
    }

    public static RenderPipeline celestialPipeline() {
        return RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.CELESTIAL));
    }
}
