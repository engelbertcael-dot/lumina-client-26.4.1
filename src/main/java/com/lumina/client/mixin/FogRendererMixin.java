package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.FogRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
public class FogRendererMixin {
    @Inject(method = "setupFog", at = @At("RETURN"))
    private void lumina$clearFreecamFog(Camera camera, int renderDistance, DeltaTracker deltaTracker, float darkenWorldAmount, ClientLevel level, boolean isBossFog, CallbackInfoReturnable<FogData> cir) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam == null || !freecam.shouldClearFog()) return;

        FogData data = cir.getReturnValue();
        if (data != null) {
            data.environmentalStart = 512.0f;
            data.environmentalEnd = 1024.0f;
            data.renderDistanceStart = 512.0f;
            data.renderDistanceEnd = 1024.0f;
            data.shouldCreateBossFog = false;
        }
    }
}
