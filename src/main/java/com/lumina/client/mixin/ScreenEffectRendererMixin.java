package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.renderer.ScreenEffectRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ScreenEffectRenderer.class)
public class ScreenEffectRendererMixin {
    @Inject(method = "submit", at = @At("HEAD"), cancellable = true)
    private void lumina$hideOverlaysInFreecam(float partialTicks, SubmitNodeCollector collector, PlayerRenderState playerState, CameraRenderState cameraState, boolean isFirstPerson, CallbackInfo ci) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam != null && freecam.isActive()) {
            ci.cancel();
        }
    }
}
