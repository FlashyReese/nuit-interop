package me.flashyreese.mods.nuit_interop.fabricskyboxes;

import com.mojang.renderpearl.api.pipeline.BlendFactor;
import com.mojang.renderpearl.api.pipeline.BlendFunction;
import com.mojang.renderpearl.api.pipeline.BlendOp;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import me.flashyreese.mods.nuit.components.Blend;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Function;

final class LegacyBlend extends Blend {
    private static final Logger LOGGER = LoggerFactory.getLogger(LegacyBlend.class);
    private static final String CUSTOM = "custom";

    static final Codec<Blend> CODEC = Codec.either(Blend.CODEC, BlendObject.CODEC).xmap(
            value -> value.map(Function.identity(), BlendObject::toBlend),
            blend -> blend instanceof LegacyBlend custom
                    ? Either.right(new BlendObject(CUSTOM, custom.blender))
                    : Either.left(blend)
    );

    private final CustomBlender blender;
    private final BlendFunction blendFunction;

    private LegacyBlend(CustomBlender blender) {
        super("normal");
        this.blender = blender;
        this.blendFunction = blender.toBlendFunction();
    }

    @Override
    public String getType() {
        return CUSTOM;
    }

    @Override
    public BlendFunction getBlendFunction() {
        return this.blendFunction;
    }

    @Override
    public Vector4f getColorModifier(float alpha) {
        return new Vector4f(
                this.blender.redAlphaEnabled() ? alpha : 1.0F,
                this.blender.greenAlphaEnabled() ? alpha : 1.0F,
                this.blender.blueAlphaEnabled() ? alpha : 1.0F,
                this.blender.alphaEnabled() ? alpha : 1.0F
        );
    }

    private record BlendObject(String type, CustomBlender blender) {
        private static final Codec<BlendObject> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.optionalFieldOf("type", "").forGetter(BlendObject::type),
                CustomBlender.CODEC.optionalFieldOf("blender", CustomBlender.DEFAULT).forGetter(BlendObject::blender)
        ).apply(instance, BlendObject::new));

        private Blend toBlend() {
            if (!CUSTOM.equals(this.type)) {
                return new Blend(this.type);
            }

            try {
                return new LegacyBlend(this.blender);
            } catch (IllegalArgumentException exception) {
                LOGGER.warn("Invalid FabricSkyBoxes custom blend, using normal blending ({})", exception.getMessage());
                return Blend.normal();
            }
        }
    }

    private record CustomBlender(boolean separateFunction, int sourceFactor, int destinationFactor, int equation,
                                 int sourceFactorAlpha, int destinationFactorAlpha, boolean redAlphaEnabled,
                                 boolean greenAlphaEnabled, boolean blueAlphaEnabled, boolean alphaEnabled) {
        private static final CustomBlender DEFAULT = new CustomBlender(false, GL11.GL_SRC_ALPHA, GL11.GL_ONE,
                GL14.GL_FUNC_ADD, GL11.GL_ZERO, GL11.GL_ZERO, false, false, false, true);

        private static final Codec<CustomBlender> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.BOOL.optionalFieldOf("separateFunction", DEFAULT.separateFunction()).forGetter(CustomBlender::separateFunction),
                Codec.INT.optionalFieldOf("sourceFactor", DEFAULT.sourceFactor()).forGetter(CustomBlender::sourceFactor),
                Codec.INT.optionalFieldOf("destinationFactor", DEFAULT.destinationFactor()).forGetter(CustomBlender::destinationFactor),
                Codec.INT.optionalFieldOf("equation", DEFAULT.equation()).forGetter(CustomBlender::equation),
                Codec.INT.optionalFieldOf("sourceFactorAlpha", DEFAULT.sourceFactorAlpha()).forGetter(CustomBlender::sourceFactorAlpha),
                Codec.INT.optionalFieldOf("destinationFactorAlpha", DEFAULT.destinationFactorAlpha()).forGetter(CustomBlender::destinationFactorAlpha),
                Codec.BOOL.optionalFieldOf("redAlphaEnabled", DEFAULT.redAlphaEnabled()).forGetter(CustomBlender::redAlphaEnabled),
                Codec.BOOL.optionalFieldOf("greenAlphaEnabled", DEFAULT.greenAlphaEnabled()).forGetter(CustomBlender::greenAlphaEnabled),
                Codec.BOOL.optionalFieldOf("blueAlphaEnabled", DEFAULT.blueAlphaEnabled()).forGetter(CustomBlender::blueAlphaEnabled),
                Codec.BOOL.optionalFieldOf("alphaEnabled", DEFAULT.alphaEnabled()).forGetter(CustomBlender::alphaEnabled)
        ).apply(instance, CustomBlender::new));

        private BlendFunction toBlendFunction() {
            BlendOp operation = switch (this.equation) {
                case GL14.GL_FUNC_ADD -> BlendOp.ADD;
                case GL14.GL_FUNC_SUBTRACT -> BlendOp.SUBTRACT;
                case GL14.GL_FUNC_REVERSE_SUBTRACT -> BlendOp.REVERSE_SUBTRACT;
                case GL14.GL_MIN -> BlendOp.MIN;
                case GL14.GL_MAX -> BlendOp.MAX;
                default -> throw new IllegalArgumentException("unknown blend equation " + this.equation);
            };

            BlendFactor source = BlendFactor.valueOf(factorName(this.sourceFactor));
            BlendFactor destination = destinationFactor(this.destinationFactor);
            return new BlendFunction(source, destination, operation,
                    this.separateFunction ? BlendFactor.valueOf(factorName(this.sourceFactorAlpha)) : source,
                    this.separateFunction ? destinationFactor(this.destinationFactorAlpha) : destination, operation);
        }

        private static BlendFactor destinationFactor(int factor) {
            if (factor == GL11.GL_SRC_ALPHA_SATURATE) {
                throw new IllegalArgumentException("SRC_ALPHA_SATURATE is a source-only blend factor");
            }
            return BlendFactor.valueOf(factorName(factor));
        }
    }

    private static String factorName(int factor) {
        return switch (factor) {
            case GL11.GL_ZERO -> "ZERO";
            case GL11.GL_ONE -> "ONE";
            case GL11.GL_SRC_COLOR -> "SRC_COLOR";
            case GL11.GL_ONE_MINUS_SRC_COLOR -> "ONE_MINUS_SRC_COLOR";
            case GL11.GL_DST_COLOR -> "DST_COLOR";
            case GL11.GL_ONE_MINUS_DST_COLOR -> "ONE_MINUS_DST_COLOR";
            case GL11.GL_SRC_ALPHA -> "SRC_ALPHA";
            case GL11.GL_ONE_MINUS_SRC_ALPHA -> "ONE_MINUS_SRC_ALPHA";
            case GL11.GL_DST_ALPHA -> "DST_ALPHA";
            case GL11.GL_ONE_MINUS_DST_ALPHA -> "ONE_MINUS_DST_ALPHA";
            case GL11.GL_SRC_ALPHA_SATURATE -> "SRC_ALPHA_SATURATE";
            case GL14.GL_CONSTANT_COLOR -> "CONSTANT_COLOR";
            case GL14.GL_ONE_MINUS_CONSTANT_COLOR -> "ONE_MINUS_CONSTANT_COLOR";
            case GL14.GL_CONSTANT_ALPHA -> "CONSTANT_ALPHA";
            case GL14.GL_ONE_MINUS_CONSTANT_ALPHA -> "ONE_MINUS_CONSTANT_ALPHA";
            default -> throw new IllegalArgumentException("unknown blend factor " + factor);
        };
    }
}
