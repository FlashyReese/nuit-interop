package me.flashyreese.mods.nuit_interop.mixin;

import com.google.gson.JsonObject;
import me.flashyreese.mods.nuit.resource.SkyboxResourceListener;
import me.flashyreese.mods.nuit_interop.NuitInterop;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;

@Mixin(SkyboxResourceListener.class)
public class MixinSkyboxResourceListener {
    @Inject(method = "prepare(Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)Ljava/util/Map;", at = @At("RETURN"), cancellable = true)
    private void nuit_interop$prepare(ResourceManager resourceManager, ProfilerFiller profiler, CallbackInfoReturnable<Map<ResourceLocation, JsonObject>> cir) {
        cir.setReturnValue(NuitInterop.getInstance().prepareSkyboxes(resourceManager, cir.getReturnValue()));
    }

    @Inject(method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V", at = @At("TAIL"))
    private void nuit_interop$apply(Map<ResourceLocation, JsonObject> skyboxJson, ResourceManager resourceManager, ProfilerFiller profiler, CallbackInfo ci) {
        NuitInterop.getInstance().applyConvertedSkyboxes(skyboxJson);
    }
}
