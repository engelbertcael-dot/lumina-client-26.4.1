package com.lumina.client.mixin;

import com.lumina.client.LuminaClient;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardInput.class)
public class KeyboardInputMixin extends ClientInput {
    @Inject(method = "tick", at = @At("TAIL"))
    private void lumina$captureFreecamMovement(CallbackInfo ci) {
        LuminaClient client = LuminaClient.getInstance();
        if (client == null) return;
        FreecamController freecam = client.getFreecamController();
        if (freecam == null || !freecam.isActive()) return;

        freecam.captureInput(this.keyPresses);
        this.keyPresses = Input.EMPTY;
        this.moveVector = Vec2.ZERO;
    }
}
