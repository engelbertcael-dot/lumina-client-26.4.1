package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Camera.class)
public abstract class CameraMixin {
    @Shadow
    private boolean detached;

    @Shadow
    protected abstract void setRotation(float yRot, float xRot);

    @Shadow
    protected abstract void setPosition(Vec3 pos);

    @Inject(method = "alignWithEntity", at = @At("HEAD"), cancellable = true)
    private void lumina$alignFreecam(float partialTicks, CallbackInfo ci) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam == null || !freecam.isActive()) return;

        this.detached = true;
        this.setRotation(freecam.getYaw(), freecam.getPitch());
        this.setPosition(freecam.getInterpolatedPosition(partialTicks));
        ci.cancel();
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void lumina$patchFreecamRenderState(CameraRenderState state, DeltaTracker deltaTracker, CallbackInfo ci) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam == null || !freecam.isActive()) return;

        state.isFirstPerson = false;
        if (freecam.shouldDisableCaveCulling()) {
            state.smartCull = false;
        }
    }

    @Inject(method = "calculateFogType", at = @At("HEAD"), cancellable = true)
    private void lumina$clearFreecamFogType(CallbackInfoReturnable<FogType> cir) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam != null && freecam.shouldClearFog()) {
            cir.setReturnValue(FogType.NONE);
        }
    }
}
