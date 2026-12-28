package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;

public class DebrisFinderModule extends Module {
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
        Y_LEVEL,
        DISTANCE,
        RAINBOW
    }

    public final ModeSetting<RenderMode> renderMode;
    public final ModeSetting<ColorMode> colorMode;

    // Range & Filters
    public final NumberSetting maxRange;
    public final BooleanSetting onlyInNether;
    public final NumberSetting minY;
    public final NumberSetting maxY;
    public final BooleanSetting rememberUnloaded;
    public final BooleanSetting showLabels;
    public final BooleanSetting skyBeams;
    public final NumberSetting beamHeight;
    public final BooleanSetting chatAlerts;

    // Colors
    public final ColorSetting debrisColor;
    public final ColorSetting highYColor;
    public final ColorSetting farColor;
    public final NumberSetting rainbowSpeed;

    // Appearance & Opacity
    public final NumberSetting outlineOpacity;
    public final NumberSetting fillOpacity;
    public final NumberSetting lineWidth;
    public final NumberSetting boxShrink;
    public final BooleanSetting throughWalls;
    public final NumberSetting pulseSpeed;

    // Tracers
    public final BooleanSetting tracers;
    public final NumberSetting tracerOpacity;

    private volatile int foundCount = 0;

    public DebrisFinderModule() {
        super(
                "debrisfinder",
                "DebrisFinder",
                "Fast Ancient Debris locator for the Nether with Y-level filters, vein tags, beams, tracers, and radar tracking.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "Visual style used to highlight Ancient Debris veins.", "Mode", RenderMode.BOTH);
        colorMode = modeSetting("color_mode", "Color Mode", "Coloring strategy for detected Ancient Debris.", "Mode", ColorMode.CUSTOM);

        // Range & Filters
        maxRange = numSetting("max_range", "Max Range", "Maximum detection distance in blocks.", "Range & Filter", 128, 16, 512, 8, 0, "m");
        onlyInNether = boolSetting("only_nether", "Nether Only", "Only scan in the Nether dimension for maximum performance.", "Range & Filter", true);
        minY = numSetting("min_y", "Min Y Level", "Ignore Ancient Debris below this Y level.", "Range & Filter", 0, 0, 128, 1, 0, "");
        maxY = numSetting("max_y", "Max Y Level", "Ignore Ancient Debris above this Y level (set to 24 for prime mining layer).", "Range & Filter", 120, 0, 128, 1, 0, "");
        rememberUnloaded = boolSetting("remember_unloaded", "Remember Unloaded", "Keep discovered veins marked even after chunks unload.", "Range & Filter", true);
        showLabels = boolSetting("show_labels", "3D Vein Labels", "Show floating vein count, Y-level & distance tags.", "Range & Filter", true);
        skyBeams = boolSetting("sky_beams", "Vertical Beams", "Project vertical beams above Ancient Debris veins.", "Range & Filter", false);
        beamHeight = numSetting("beam_height", "Beam Height", "Vertical height of debris locator beams.", "Range & Filter", 32, 8, 96, 4, 0, "m")
                .visibleWhen(() -> skyBeams.get() || renderMode.get() == RenderMode.BEACON);
        chatAlerts = boolSetting("chat_alerts", "Chat Alerts", "Notify in chat with XYZ coordinates when a new Ancient Debris vein is found.", "Range & Filter", false);

        // Colors
        debrisColor = colorSetting("debris_color", "Debris Color", "Primary highlight color for Ancient Debris (and Y <= 24 veins in Y-Level mode).", "Colors", 0xF59E0B)
                .visibleWhen(() -> colorMode.get() != ColorMode.RAINBOW);
        highYColor = colorSetting("high_y_color", "High-Y Color", "Color for Ancient Debris above Y=24 when Color Mode is Y Level.", "Colors", 0xA855F7)
                .visibleWhen(() -> colorMode.get() == ColorMode.Y_LEVEL);
        farColor = colorSetting("far_color", "Far Color", "Color for distant Ancient Debris in Distance mode.", "Colors", 0xEF4444)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        // Appearance & Opacity
        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Transparency of Ancient Debris outlines.", "Appearance", 95, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Transparency of Ancient Debris box fills.", "Appearance", 30, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of highlight outline strokes.", "Appearance", 2.5, 1.0, 5.0, 0.25, 2, "px");
        boxShrink = numSetting("box_shrink", "Box Inset", "Slightly inset the highlight box inward.", "Appearance", 0.0, 0.0, 0.15, 0.01, 2, "");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render Ancient Debris highlights visible through Netherrack and terrain.", "Appearance", true);
        pulseSpeed = numSetting("pulse_speed", "Pulse Speed", "Breathing animation speed in Pulse mode.", "Appearance", 1.4, 0.2, 4.0, 0.1, 1, "x")
                .visibleWhen(() -> renderMode.get() == RenderMode.PULSE);

        // Tracers
        tracers = boolSetting("tracers", "Tracers", "Draw lines pointing straight to nearby Ancient Debris veins.", "Tracers", false);
        tracerOpacity = numSetting("tracer_opacity", "Tracer Opacity", "Opacity of Ancient Debris tracer lines.", "Tracers", 75, 5, 100, 1, 0, "%")
                .visibleWhen(tracers::get);
    }

    public int getFoundCount() {
        return foundCount;
    }

    public void setFoundCount(int count) {
        this.foundCount = count;
    }

    @Override
    public String getHudInfo() {
        return foundCount + (foundCount == 1 ? " block" : " blocks");
    }
}
