package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;

public class SpawnerFinderModule extends Module {
    public enum RenderMode {
        BOTH,
        OUTLINE,
        FILL,
        CORNERS,
        PULSE,
        BEACON
    }

    public enum ColorMode {
        CUSTOM,
        MOB_TYPE,
        DISTANCE,
        RAINBOW
    }

    public final ModeSetting<RenderMode> renderMode;
    public final ModeSetting<ColorMode> colorMode;

    public final BooleanSetting mobSpawners;
    public final BooleanSetting trialSpawners;

    public final ColorSetting spawnerColor;
    public final ColorSetting trialSpawnerColor;
    public final ColorSetting farColor;
    public final NumberSetting rainbowSpeed;

    public final NumberSetting outlineOpacity;
    public final NumberSetting fillOpacity;
    public final NumberSetting lineWidth;
    public final NumberSetting boxShrink;
    public final BooleanSetting throughWalls;
    public final NumberSetting pulseSpeed;
    public final BooleanSetting activationRangeRing;
    public final NumberSetting maxRange;

    public final BooleanSetting tracers;
    public final NumberSetting tracerOpacity;

    private volatile int lastFoundCount = 0;

    public SpawnerFinderModule() {
        super(
                "spawnerfinder",
                "SpawnerFinder",
                "Highlights monster spawners and trial spawners with full color, mode, and opacity controls.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "Visual style used to highlight spawners.", "Mode", RenderMode.BOTH);
        colorMode = modeSetting("color_mode", "Color Mode", "Coloring strategy for detected spawners.", "Mode", ColorMode.CUSTOM);

        mobSpawners = boolSetting("mob_spawners", "Mob Spawners", "Highlight classic monster spawners.", "Targets", true);
        trialSpawners = boolSetting("trial_spawners", "Trial Spawners", "Highlight trial chamber spawners.", "Targets", true);

        spawnerColor = colorSetting("spawner_color", "Spawner Color", "Highlight color for mob spawners.", "Colors", 0xFF4D6D)
                .visibleWhen(() -> colorMode.get() == ColorMode.CUSTOM || colorMode.get() == ColorMode.DISTANCE);
        trialSpawnerColor = colorSetting("trial_spawner_color", "Trial Spawner Color", "Highlight color for trial spawners.", "Colors", 0xFB923C)
                .visibleWhen(() -> colorMode.get() == ColorMode.CUSTOM && trialSpawners.get());
        farColor = colorSetting("far_color", "Far Color", "Color for distant spawners in distance mode.", "Colors", 0x818CF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Transparency of the spawner outline.", "Appearance", 95, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Transparency of the spawner fill.", "Appearance", 28, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of spawner outline strokes.", "Appearance", 2.5, 1.0, 5.0, 0.25, 2, "px");
        boxShrink = numSetting("box_shrink", "Box Inset", "Inset margin around the spawner block.", "Appearance", 0.0, 0.0, 0.15, 0.01, 2, "");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render spawner highlights through solid blocks.", "Appearance", true);
        pulseSpeed = numSetting("pulse_speed", "Pulse Speed", "Breathing animation speed in Pulse mode.", "Appearance", 1.4, 0.2, 4.0, 0.1, 1, "x")
                .visibleWhen(() -> renderMode.get() == RenderMode.PULSE);
        activationRangeRing = boolSetting("activation_ring", "Activation Ring", "Draw the 16-block player activation ring around spawners.", "Appearance", false);
        maxRange = numSetting("max_range", "Max Range", "Maximum detection distance in blocks.", "Appearance", 160, 16, 256, 8, 0, "m");

        tracers = boolSetting("tracers", "Tracers", "Draw lines pointing to nearby spawners.", "Tracers", false);
        tracerOpacity = numSetting("tracer_opacity", "Tracer Opacity", "Opacity of spawner tracer lines.", "Tracers", 75, 5, 100, 1, 0, "%")
                .visibleWhen(tracers::get);
    }

    public int getLastFoundCount() {
        return lastFoundCount;
    }

    public void setLastFoundCount(int count) {
        this.lastFoundCount = count;
    }

    @Override
    public String getHudInfo() {
        return ModeSetting.formatEnum(renderMode.get()) + " (" + lastFoundCount + ")";
    }
}
