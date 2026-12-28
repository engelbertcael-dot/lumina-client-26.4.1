package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
public class GameRendererMixin {
    @Inject(method = "renderItemInHand", at = @At("HEAD"), cancellable = true)
    private void lumina$hideHandInFreecam(CameraRenderState cameraState, PlayerRenderState playerState, GpuTextureView target, CallbackInfo ci) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam != null && freecam.isActive()) {
            ci.cancel();
        }
    }
}
