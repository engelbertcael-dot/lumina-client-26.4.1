package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class EntityMixin {
    @Inject(method = "turn", at = @At("HEAD"), cancellable = true)
    private void lumina$redirectFreecamLook(double yawDelta, double pitchDelta, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || (Object) this != mc.player) return;

        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam == null || !freecam.isActive()) return;

        freecam.turn(yawDelta, pitchDelta);
        ci.cancel();
    }
}
