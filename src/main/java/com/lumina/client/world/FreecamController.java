package com.lumina.client.world;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.FreecamModule;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;

public class FreecamController {
    private boolean active = false;

    private Vec3 prevPos = Vec3.ZERO;
    private Vec3 pos = Vec3.ZERO;
    private Vec3 velocity = Vec3.ZERO;

    private float yaw = 0.0f;
    private float pitch = 0.0f;
    private float lastPlayerHealth = -1.0f;
    private boolean savedSmartCull = true;
    private boolean smartCullOverridden = false;

    private Input capturedInput = Input.EMPTY;

    public boolean isActive() {
        return active;
    }

    public boolean activate(Minecraft mc) {
        if (mc == null || mc.player == null || mc.level == null) {
            return false;
        }
        LocalPlayer player = mc.player;
        Vec3 start = player.getEyePosition();
        this.pos = start;
        this.prevPos = start;
        this.velocity = Vec3.ZERO;
        this.yaw = player.getYRot();
        this.pitch = player.getXRot();
        this.lastPlayerHealth = player.getHealth();
        this.capturedInput = Input.EMPTY;
        this.active = true;
        applySmartCull(mc);
        return true;
    }

    public void deactivate() {
        this.active = false;
        this.velocity = Vec3.ZERO;
        this.capturedInput = Input.EMPTY;
        this.lastPlayerHealth = -1.0f;
        restoreSmartCull(Minecraft.getInstance());
    }

    private void applySmartCull(Minecraft mc) {
        if (mc == null) return;
        boolean wantDisable = shouldDisableCaveCulling();
        if (wantDisable) {
            if (!smartCullOverridden) {
                savedSmartCull = mc.smartCull;
                smartCullOverridden = true;
            }
            if (mc.smartCull) {
                mc.smartCull = false;
                invalidateOcclusion(mc);
            } else {
                invalidateOcclusion(mc);
            }
        } else {
            restoreSmartCull(mc);
        }
    }

    private void restoreSmartCull(Minecraft mc) {
        if (mc == null || !smartCullOverridden) return;
        mc.smartCull = savedSmartCull;
        smartCullOverridden = false;
        invalidateOcclusion(mc);
    }

    private static void invalidateOcclusion(Minecraft mc) {
        if (mc != null && mc.levelRenderer != null && mc.levelRenderer.sectionOcclusionGraph() != null) {
            mc.levelRenderer.sectionOcclusionGraph().invalidate();
        }
    }

    public void captureInput(Input input) {
        this.capturedInput = input != null ? input : Input.EMPTY;
    }

    public void turn(double yawDelta, double pitchDelta) {
        if (!active) return;
        this.yaw += (float) (yawDelta * 0.15);
        this.pitch = Math.clamp(this.pitch + (float) (pitchDelta * 0.15), -90.0f, 90.0f);
    }

    public void onClientTick(Minecraft mc) {
        FreecamModule mod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);
        if (mod == null) return;

        if (!active) {
            if (mod.isEnabled()) {
                mod.setEnabled(false);
            }
            return;
        }

        // Auto-disable on disconnect / dimension unload
        if (mc.player == null || mc.level == null) {
            mod.setEnabled(false);
            return;
        }

        // Keep cave culling synced live if toggled in ClickGUI while active
        boolean wantNoCull = mod.disableCaveCulling.get();
        if (wantNoCull && mc.smartCull) {
            applySmartCull(mc);
        } else if (!wantNoCull && smartCullOverridden) {
            restoreSmartCull(mc);
        }

        // Auto-disable on damage
        float currentHealth = mc.player.getHealth();
        if (mod.disableOnDamage.get() && lastPlayerHealth > 0.0f && currentHealth < lastPlayerHealth) {
            mod.setEnabled(false);
            mc.player.sendSystemMessage(Component.literal("[Lumina] ")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal("Freecam disabled because you took damage!").withStyle(ChatFormatting.RED)));
            return;
        }
        lastPlayerHealth = currentHealth;

        this.prevPos = this.pos;

        // If a screen (like ClickGUI or chat) is open, smoothly brake to a stop
        if (mc.gui.screen() != null) {
            this.capturedInput = Input.EMPTY;
        }

        double forward = (capturedInput.forward() ? 1.0 : 0.0) - (capturedInput.backward() ? 1.0 : 0.0);
        double strafe = (capturedInput.left() ? 1.0 : 0.0) - (capturedInput.right() ? 1.0 : 0.0);
        double vertical = (capturedInput.jump() ? 1.0 : 0.0) - (capturedInput.shift() ? 1.0 : 0.0);

        double speedBoost = capturedInput.sprint() ? mod.sprintMultiplier.get() : 1.0;
        double hSpeed = mod.horizontalSpeed.get() * 0.48 * speedBoost;
        double vSpeed = mod.verticalSpeed.get() * 0.42 * speedBoost;

        double yawRad = Math.toRadians(this.yaw);
        double pitchRad = Math.toRadians(this.pitch);

        Vec3 targetVel;
        if (mod.controlMode.get() == FreecamModule.ControlMode.SPECTATOR) {
            double cosPitch = Math.cos(pitchRad);
            Vec3 lookVec = new Vec3(-Math.sin(yawRad) * cosPitch, -Math.sin(pitchRad), Math.cos(yawRad) * cosPitch);
            Vec3 leftVec = new Vec3(Math.cos(yawRad), 0.0, Math.sin(yawRad));

            Vec3 move = lookVec.scale(forward).add(leftVec.scale(strafe));
            if (move.lengthSqr() > 1.0) {
                move = move.normalize();
            }
            targetVel = move.scale(hSpeed).add(0.0, vertical * vSpeed, 0.0);
        } else {
            Vec3 fwdVec = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
            Vec3 leftVec = new Vec3(Math.cos(yawRad), 0.0, Math.sin(yawRad));

            Vec3 horiz = fwdVec.scale(forward).add(leftVec.scale(strafe));
            if (horiz.lengthSqr() > 1.0) {
                horiz = horiz.normalize();
            }
            targetVel = new Vec3(horiz.x * hSpeed, vertical * vSpeed, horiz.z * hSpeed);
        }

        double smooth = Math.clamp(mod.smoothness.get() / 100.0, 0.0, 0.90);
        double blend = 1.0 - smooth;
        this.velocity = this.velocity.scale(smooth).add(targetVel.scale(blend));
        if (this.velocity.lengthSqr() < 1.0e-6) {
            this.velocity = Vec3.ZERO;
        }
        this.pos = this.pos.add(this.velocity);
    }

    public Vec3 getPosition() {
        return pos;
    }

    public Vec3 getInterpolatedPosition(float partialTicks) {
        return prevPos.lerp(pos, partialTicks);
    }

    public float getYaw() {
        return yaw;
    }

    public float getPitch() {
        return pitch;
    }

    public boolean shouldDisableCaveCulling() {
        if (!active) return false;
        FreecamModule mod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);
        return mod != null && mod.disableCaveCulling.get();
    }

    public boolean shouldUseNightVision() {
        if (!active) return false;
        FreecamModule mod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);
        return mod != null && mod.nightVision.get();
    }

    public boolean shouldClearFog() {
        if (!active) return false;
        FreecamModule mod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);
        return mod != null && mod.clearFog.get();
    }

    public boolean shouldPreventInteractions() {
        if (!active) return false;
        FreecamModule mod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);
        return mod != null && mod.preventInteractions.get();
    }
}
