package me.flashyreese.mods.nuit_interop.sky;

import com.google.common.collect.ImmutableList;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.math.Axis;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import me.flashyreese.mods.nuit.api.skyboxes.RenderableSkybox;
import me.flashyreese.mods.nuit.api.skyboxes.SkyboxRenderContext;
import me.flashyreese.mods.nuit.api.skyboxes.SkyboxTextureProvider;
import me.flashyreese.mods.nuit.components.UVRange;
import me.flashyreese.mods.nuit.render.NuitRenderBackend;
import me.flashyreese.mods.nuit.util.Utils;
import me.flashyreese.mods.nuit_interop.config.NuitInteropConfig;
import me.flashyreese.mods.nuit_interop.fabricskyboxes.LegacyFsbRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.*;

import java.util.List;
import java.util.stream.Stream;

public class OptiFineCustomSky implements RenderableSkybox, SkyboxTextureProvider {
    private static final float MIN_END_FLASH_INTENSITY = 0.00001F;
    private static final Identifier DEFAULT_SUN = Identifier.withDefaultNamespace("textures/environment/celestial/sun.png");
    private static final Identifier[] DEFAULT_MOON_PHASES = new Identifier[]{
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/full_moon.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/waning_gibbous.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/third_quarter.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/waning_crescent.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/new_moon.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/waxing_crescent.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/first_quarter.png"),
            Identifier.withDefaultNamespace("textures/environment/celestial/moon/waxing_gibbous.png")
    };

    public static final Codec<OptiFineCustomSky> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            OptiFineSkyLayer.CODEC.listOf().optionalFieldOf("layers", ImmutableList.of()).forGetter(OptiFineCustomSky::getLayers),
            Level.RESOURCE_KEY_CODEC.fieldOf("world").forGetter(OptiFineCustomSky::getWorldResourceKey)
    ).apply(instance, OptiFineCustomSky::new));

    private final List<OptiFineSkyLayer> layers;
    private final ResourceKey<Level> worldResourceKey;
    private boolean active = true;

    public OptiFineCustomSky(List<OptiFineSkyLayer> layers, ResourceKey<Level> worldResourceKey) {
        this.layers = layers;
        this.worldResourceKey = worldResourceKey;
    }

    @Override
    public void render(SkyboxRenderContext context) {
        this.renderSky(context);
    }

    private void renderEndSky(SkyboxRenderContext context, Matrix4fStack matrix4fStack, ClientLevel level, float tickDelta, float celestialAngle) {
        this.renderEndSkyTexture(context);
        this.renderLayers(matrix4fStack, level, tickDelta, celestialAngle);

        float intensity = context.endFlashIntensity();
        if (intensity > MIN_END_FLASH_INTENSITY) {
            context.renderEndFlash(intensity, context.endFlashXAngle(), context.endFlashYAngle());
        }
    }

    public void renderSky(SkyboxRenderContext context) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        if (level == null) {
            return;
        }

        context.applyFog();
        Matrix4fStack matrix4fStack = context.skyModelViewStack();
        float tickDelta = context.tickDelta();
        float sunAngleDegrees = context.sunAngle();
        float celestialAngle = Mth.positiveModulo(sunAngleDegrees / 360.0F, 1.0F);
        if (level.dimensionType().skybox() == DimensionType.Skybox.END) {
            this.renderEndSky(context, matrix4fStack, level, tickDelta, celestialAngle);
            return;
        }

        float sunAngle = sunAngleDegrees * Mth.DEG_TO_RAD;
        float moonAngle = minecraft.gameRenderer.mainCamera().attributeProbe()
                .getValue(EnvironmentAttributes.MOON_ANGLE, tickDelta) * Mth.DEG_TO_RAD;
        float rainLevel = 1.0F - level.getRainLevel(tickDelta);
        Vector4fc sunriseOrSunsetColor = context.sunriseAndSunsetColor();
        MoonPhase moonPhase = context.moonPhase();
        Vector3fc skyColor = context.skyColor();

        context.renderSkyDisc(skyColor);
        if (sunriseOrSunsetColor.w() > 0F) {
            this.renderSunriseAndSunset(matrix4fStack, sunAngle, sunriseOrSunsetColor);
        }

        matrix4fStack.pushMatrix();
        matrix4fStack.rotate(Axis.YP.rotationDegrees(-90.0F));
        this.renderLayers(matrix4fStack, level, tickDelta, celestialAngle);
        matrix4fStack.popMatrix();

        this.renderSunMoon(matrix4fStack, sunAngle, moonAngle, moonPhase, rainLevel);
        if (NuitInteropConfig.INSTANCE.skyOccluder == NuitInteropConfig.SkyOccluderMode.ON) {
            context.renderSkyOccluder();
        }
    }

    private void renderSunriseAndSunset(Matrix4f modelViewMatrix, float sunAngle, Vector4fc sunriseOrSunsetColor) {
        float zRotation = Mth.sin(sunAngle) < 0.0F ? 180.0F : 0.0F;
        Matrix4f sunriseModelViewMatrix = new Matrix4f(modelViewMatrix)
                .rotate(Axis.XP.rotationDegrees(90.0F))
                .rotate(Axis.ZP.rotationDegrees(zRotation + 90.0F));

        RenderPipeline pipeline = RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.SUNRISE_SUNSET));
        try (ByteBufferBuilder byteBufferBuilder = LegacyFsbRenderer.byteBufferBuilder(pipeline, 18)) {
            int color = ARGB.colorFromVector4f(sunriseOrSunsetColor);
            int transparentColor = color & 0x00FFFFFF;

            BufferBuilder bufferBuilder = LegacyFsbRenderer.bufferBuilder(byteBufferBuilder, pipeline);
            bufferBuilder.addVertex(0.0F, 100.0F, 0.0F).setColor(color);
            for (int i = 0; i <= 16; i++) {
                float angleRadians = (float) i * Mth.TWO_PI / 16.0F;
                float x = Mth.sin(angleRadians);
                float y = Mth.cos(angleRadians);
                float z = -y * 40.0F * sunriseOrSunsetColor.w();
                bufferBuilder.addVertex(x * 120.0F, y * 120.0F, z).setColor(transparentColor);
            }
            GpuBufferSlice dynamicTransforms = NuitRenderBackend.createDynamicTransforms(sunriseModelViewMatrix, new Vector4f(1.0F, 1.0F, 1.0F, 1.0F));
            NuitRenderBackend.draw(pipeline, bufferBuilder.buildOrThrow(), dynamicTransforms);
        }
    }

    private void renderSunMoon(Matrix4fStack matrix4fStack, float sunAngle, float moonAngle, MoonPhase moonPhase, float rainLevel) {
        matrix4fStack.pushMatrix();
        try {
            matrix4fStack.rotate(Axis.YP.rotationDegrees(-90.0F));
            matrix4fStack.pushMatrix();
            try {
                matrix4fStack.rotate(Axis.XP.rotation(sunAngle));
                GpuBufferSlice dynamicTransforms = NuitRenderBackend.createDynamicTransforms(new Matrix4f(matrix4fStack), new Vector4f(1.0F, 1.0F, 1.0F, rainLevel));
                LegacyFsbRenderer.drawCelestialQuad(LegacyFsbRenderer.celestialPipeline(), dynamicTransforms, DEFAULT_SUN, 30.0F, 100.0F, new UVRange(0.0F, 0.0F, 1.0F, 1.0F));
            } finally {
                matrix4fStack.popMatrix();
            }

            matrix4fStack.pushMatrix();
            try {
                matrix4fStack.rotate(Axis.XP.rotation(moonAngle));
                GpuBufferSlice dynamicTransforms = NuitRenderBackend.createDynamicTransforms(new Matrix4f(matrix4fStack), new Vector4f(1.0F, 1.0F, 1.0F, rainLevel));
                LegacyFsbRenderer.drawCelestialQuad(LegacyFsbRenderer.celestialPipeline(), dynamicTransforms, DEFAULT_MOON_PHASES[moonPhase.index()], 20.0F, 100.0F, new UVRange(0.0F, 0.0F, 1.0F, 1.0F));
            } finally {
                matrix4fStack.popMatrix();
            }
        } finally {
            matrix4fStack.popMatrix();
        }
    }

    private void renderEndSkyTexture(SkyboxRenderContext context) {
        RenderPipeline pipeline = RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.END_SKY));
        try (ByteBufferBuilder byteBufferBuilder = LegacyFsbRenderer.byteBufferBuilder(pipeline, 24)) {
            BufferBuilder builder = LegacyFsbRenderer.bufferBuilder(byteBufferBuilder, pipeline);
            for (int face = 0; face < 6; ++face) {
                Matrix4f matrix4f = Utils.getMatrixForRotatedFace(face);
                builder.addVertex(matrix4f, -100.0F, -100.0F, -100.0F).setUv(0.0F, 0.0F).setColor(0xFF282828);
                builder.addVertex(matrix4f, -100.0F, -100.0F, 100.0F).setUv(0.0F, 16.0F).setColor(0xFF282828);
                builder.addVertex(matrix4f, 100.0F, -100.0F, 100.0F).setUv(16.0F, 16.0F).setColor(0xFF282828);
                builder.addVertex(matrix4f, 100.0F, -100.0F, -100.0F).setUv(16.0F, 0.0F).setColor(0xFF282828);
            }

            GpuBufferSlice dynamicTransforms = NuitRenderBackend.createDynamicTransforms();
            LegacyFsbRenderer.drawTexturedMesh(pipeline, builder.buildOrThrow(), dynamicTransforms, context.endSkyTexture());
        }
    }

    private void renderLayers(Matrix4fStack matrix4fStack, Level level, float tickDelta, float celestialAngle) {
        long timeOfDay = level.getDefaultClockTime();
        int clampedTimeOfDay = (int) (timeOfDay % 24000L);
        float rainGradient = level.getRainLevel(tickDelta);
        float thunderGradient = level.getThunderLevel(tickDelta);
        if (rainGradient > 0.0F) {
            thunderGradient /= rainGradient;
        }

        for (OptiFineSkyLayer optiFineSkyLayer : this.layers) {
            if (optiFineSkyLayer.isActive(timeOfDay, clampedTimeOfDay)) {
                optiFineSkyLayer.render(level, matrix4fStack, clampedTimeOfDay, celestialAngle, rainGradient, thunderGradient);
            }
        }
    }

    @Override
    public void tick(ClientLevel clientLevel) {
        this.active = true;
        DimensionType dimensionType = clientLevel.dimensionType();
        if (!OptiFineWorldMatcher.matches(
                this.worldResourceKey.identifier(),
                clientLevel.dimension().identifier(),
                dimensionType.skybox(),
                dimensionType.cardinalLightType()
        )) {
            this.layers.forEach(OptiFineSkyLayer::resetPositionAlpha);
            this.active = false;
        } else {
            this.layers.forEach(layer -> layer.tick(clientLevel));
        }
    }

    @Override
    public boolean isActive() {
        return NuitInteropConfig.INSTANCE.interoperability && this.active;
    }

    public List<OptiFineSkyLayer> getLayers() {
        return this.layers;
    }

    public ResourceKey<Level> getWorldResourceKey() {
        return this.worldResourceKey;
    }

    @Override
    public List<Identifier> getTexturesToRegister() {
        return Stream.concat(this.layers.stream().map(OptiFineSkyLayer::getSource), Stream.concat(Stream.of(DEFAULT_SUN), Stream.of(DEFAULT_MOON_PHASES)))
                .distinct()
                .toList();
    }
}
