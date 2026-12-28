package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import net.minecraft.client.renderer.state.LightmapRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LightmapRenderStateExtractor.class)
public class LightmapRenderStateExtractorMixin {
    @Shadow
    private boolean needsUpdate;

    @Unique
    private boolean lumina$wasNightVision = false;

    @Inject(method = "extract", at = @At("HEAD"))
    private void lumina$forceUpdateOnToggle(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        boolean active = isNightVisionActive();
        if (active != lumina$wasNightVision) {
            this.needsUpdate = true;
            lumina$wasNightVision = active;
        }
    }

    @Inject(method = "extract", at = @At("TAIL"))
    private void lumina$applyFreecamNightVision(LightmapRenderState state, float partialTicks, CallbackInfo ci) {
        if (!isNightVisionActive()) return;
        state.nightVisionEffectIntensity = 1.0f;
        state.brightness = Math.max(state.brightness, 1.0f);
        state.darknessEffectScale = 0.0f;
        state.bossOverlayWorldDarkening = 0.0f;
        state.nightVisionColor = LightmapRenderStateExtractor.WHITE;
    }

    @Unique
    private static boolean isNightVisionActive() {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return false;
        FreecamController freecam = client.getFreecamController();
        return freecam != null && freecam.shouldUseNightVision();
    }
}
