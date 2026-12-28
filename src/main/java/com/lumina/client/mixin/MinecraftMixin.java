package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void lumina$blockAttackInFreecam(CallbackInfoReturnable<Boolean> cir) {
        if (shouldBlock()) {
            cir.setReturnValue(false);
        }
    }

    @Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
    private void lumina$blockContinueAttackInFreecam(boolean leftClick, CallbackInfo ci) {
        if (shouldBlock()) {
            ci.cancel();
        }
    }

    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void lumina$blockUseItemInFreecam(CallbackInfo ci) {
        if (shouldBlock()) {
            ci.cancel();
        }
    }

    @Inject(method = "pickBlockOrEntity", at = @At("HEAD"), cancellable = true)
    private void lumina$blockPickInFreecam(CallbackInfo ci) {
        if (shouldBlock()) {
            ci.cancel();
        }
    }

    private static boolean shouldBlock() {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return false;
        FreecamController freecam = client.getFreecamController();
        return freecam != null && freecam.shouldPreventInteractions();
    }
}
