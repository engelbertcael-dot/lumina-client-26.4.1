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

    // Targets
    public final BooleanSetting mobSpawners;
    public final BooleanSetting trialSpawners;

    // Above Ground / Surface Projection
    public final BooleanSetting surfaceLocator;
    public final BooleanSetting surfaceRings;
    public final BooleanSetting horizontalRange;

    // Long Range & Discovery
    public final NumberSetting maxRange;
    public final BooleanSetting rememberUnloaded;
    public final BooleanSetting distanceScaling;
    public final BooleanSetting skyBeams;
    public final NumberSetting beamHeight;
    public final BooleanSetting showLabels;
    public final BooleanSetting chatAlerts;

    // Colors
    public final ColorSetting spawnerColor;
    public final ColorSetting trialSpawnerColor;
    public final ColorSetting farColor;
    public final NumberSetting rainbowSpeed;

    // Appearance
    public final NumberSetting outlineOpacity;
    public final NumberSetting fillOpacity;
    public final NumberSetting lineWidth;
    public final NumberSetting boxShrink;
    public final BooleanSetting throughWalls;
    public final NumberSetting pulseSpeed;
    public final BooleanSetting activationRangeRing;

    // Tracers
    public final BooleanSetting tracers;
    public final NumberSetting tracerOpacity;

    private volatile int lastFoundCount = 0;

    public SpawnerFinderModule() {
        super(
                "spawnerfinder",
                "SpawnerFinder",
                "Long-range mob & trial spawner locator with sky beams, 3D mob labels, alerts, and persistent memory.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "Visual style used to highlight spawners.", "Mode", RenderMode.BOTH);
        colorMode = modeSetting("color_mode", "Color Mode", "Coloring strategy for detected spawners.", "Mode", ColorMode.MOB_TYPE);

        mobSpawners = boolSetting("mob_spawners", "Mob Spawners", "Highlight classic monster spawners.", "Targets", true);
        trialSpawners = boolSetting("trial_spawners", "Trial Spawners", "Highlight trial chamber spawners.", "Targets", true);

        // Above Ground / Surface Projection
        surfaceLocator = boolSetting("surface_locator", "Above-Ground Locator", "Project spawner beams & depth tags all the way up through the surface.", "Above Ground", true);
        surfaceRings = boolSetting("surface_rings", "Surface Dig Rings", "Draw glowing target rings on the surface directly above underground spawners.", "Above Ground", true)
                .visibleWhen(surfaceLocator::get);
        horizontalRange = boolSetting("horizontal_range", "Horizontal (XZ) Range", "Measure range horizontally so high-altitude flight spots deep spawners.", "Above Ground", true);

        // Long Range
        maxRange = numSetting("max_range", "Max Range", "Maximum spawner locator range in blocks.", "Long Range", 640, 32, 2048, 16, 0, "m");
        rememberUnloaded = boolSetting("remember_unloaded", "Remember Unloaded", "Keep tracking discovered spawners even after chunks unload.", "Long Range", true);
        distanceScaling = boolSetting("distance_scaling", "Distance Boost", "Enlarge distant spawner boxes so they stay clearly visible far away.", "Long Range", true);
        skyBeams = boolSetting("sky_beams", "Sky Beams", "Project tall sky pillars above every discovered spawner.", "Long Range", true);
        beamHeight = numSetting("beam_height", "Beam Height", "Vertical height of spawner sky beams.", "Long Range", 96, 16, 192, 8, 0, "m")
                .visibleWhen(() -> skyBeams.get() || renderMode.get() == RenderMode.BEACON);
        showLabels = boolSetting("show_labels", "3D Mob & Distance Labels", "Show floating mob name & distance tags above spawners.", "Long Range", true);
        chatAlerts = boolSetting("chat_alerts", "Discovery Chat Alerts", "Print coordinates in chat whenever a new spawner is detected.", "Long Range", true);

        // Colors
        spawnerColor = colorSetting("spawner_color", "Spawner Color", "Highlight color for mob spawners.", "Colors", 0xFF4D6D)
                .visibleWhen(() -> colorMode.get() == ColorMode.CUSTOM || colorMode.get() == ColorMode.DISTANCE);
        trialSpawnerColor = colorSetting("trial_spawner_color", "Trial Spawner Color", "Highlight color for trial spawners.", "Colors", 0xFB923C)
                .visibleWhen(() -> colorMode.get() == ColorMode.CUSTOM && trialSpawners.get());
        farColor = colorSetting("far_color", "Far Color", "Color for distant spawners in distance mode.", "Colors", 0x818CF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        // Appearance
        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Transparency of the spawner outline.", "Appearance", 95, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Transparency of the spawner fill.", "Appearance", 28, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of spawner outline strokes.", "Appearance", 2.5, 1.0, 5.0, 0.25, 2, "px");
        boxShrink = numSetting("box_shrink", "Box Inset", "Inset margin around the spawner block.", "Appearance", 0.0, 0.0, 0.15, 0.01, 2, "");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render spawner highlights through solid blocks.", "Appearance", true);
        pulseSpeed = numSetting("pulse_speed", "Pulse Speed", "Breathing animation speed in Pulse mode.", "Appearance", 1.4, 0.2, 4.0, 0.1, 1, "x")
                .visibleWhen(() -> renderMode.get() == RenderMode.PULSE);
        activationRangeRing = boolSetting("activation_ring", "Activation Ring", "Draw the 16-block player activation ring around spawners.", "Appearance", false);

        // Tracers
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
