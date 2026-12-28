package com.lumina.client.module.impl;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;
import com.lumina.client.world.FreecamController;
import net.minecraft.client.Minecraft;

public class FreecamModule extends Module {
    public enum ControlMode {
        CREATIVE,
        SPECTATOR
    }

    public final ModeSetting<ControlMode> controlMode;

    public final NumberSetting horizontalSpeed;
    public final NumberSetting verticalSpeed;
    public final NumberSetting sprintMultiplier;
    public final NumberSetting smoothness;

    public final BooleanSetting disableCaveCulling;
    public final BooleanSetting nightVision;
    public final BooleanSetting clearFog;
    public final BooleanSetting preventInteractions;
    public final BooleanSetting disableOnDamage;
    public final BooleanSetting showBodyMarker;
    public final ColorSetting bodyMarkerColor;

    public FreecamModule() {
        super(
                "freecam",
                "Freecam",
                "Detach your camera and fly freely through walls to scout caves, bases, storage, and spawners.",
                Category.VISUALS,
                false
        );

        controlMode = modeSetting("control_mode", "Flight Mode", "Creative keeps WASD flat; Spectator flies toward your crosshair pitch.", "Movement", ControlMode.CREATIVE);
        horizontalSpeed = numSetting("h_speed", "Horizontal Speed", "Base forward and strafe flight speed.", "Movement", 1.2, 0.2, 5.0, 0.1, 1, "x");
        verticalSpeed = numSetting("v_speed", "Vertical Speed", "Up (Space) and down (Shift) flight speed.", "Movement", 1.0, 0.2, 5.0, 0.1, 1, "x");
        sprintMultiplier = numSetting("sprint_mult", "Sprint Boost", "Speed multiplier while holding Sprint.", "Movement", 2.5, 1.0, 5.0, 0.1, 1, "x");
        smoothness = numSetting("smoothness", "Glide Smoothness", "Higher values add smooth cinematic inertia; 0% stops instantly.", "Movement", 40, 0, 90, 5, 0, "%");

        disableCaveCulling = boolSetting("no_cave_cull", "Underground Cave X-Ray", "Disable cave culling (Vanilla & Sodium) so you see caves & rooms around you underground.", "Underground Vision", true);
        nightVision = boolSetting("night_vision", "Underground Fullbright", "Light up pitch-black caves, tunnels, and underground bases while in Freecam.", "Underground Vision", true);
        clearFog = boolSetting("clear_fog", "Clear Fog & Liquids", "Remove lava, water, darkness, and cave fog while scouting in Freecam.", "Underground Vision", true);
        preventInteractions = boolSetting("prevent_interact", "Block Interactions", "Prevent accidental breaking, placing, or attacking at your parked body.", "Behavior", true);
        disableOnDamage = boolSetting("disable_on_damage", "Snap Back on Damage", "Automatically exit Freecam if your player takes damage.", "Behavior", true);
        showBodyMarker = boolSetting("body_marker", "Body Return Marker", "Highlight your parked body with a 3D box and distance label.", "Visuals", true);
        bodyMarkerColor = colorSetting("body_color", "Marker Color", "Color of the parked player return marker.", "Visuals", 0x22D3EE)
                .visibleWhen(showBodyMarker::get);
    }

    @Override
    protected void onEnable() {
        FreecamController controller = LuminaClient.getInstance() != null
                ? LuminaClient.getInstance().getFreecamController()
                : null;
        if (controller != null) {
            if (!controller.activate(Minecraft.getInstance())) {
                setEnabled(false);
            }
        }
    }

    @Override
    protected void onDisable() {
        FreecamController controller = LuminaClient.getInstance() != null
                ? LuminaClient.getInstance().getFreecamController()
                : null;
        if (controller != null) {
            controller.deactivate();
        }
    }

    @Override
    public String getHudInfo() {
        FreecamController controller = LuminaClient.getInstance() != null
                ? LuminaClient.getInstance().getFreecamController()
                : null;
        if (controller == null || !controller.isActive()) return "";
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return "";
        int dist = (int) Math.round(controller.getPosition().distanceTo(mc.player.getEyePosition()));
        return dist + "m";
    }
}
