package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;

public class StorageFinderModule extends Module {
    public enum RenderMode {
        BOTH,
        OUTLINE,
        FILL,
        CORNERS,
        PULSE,
        FLAT
    }

    public enum ColorMode {
        PER_TYPE,
        UNIFIED,
        DISTANCE,
        RAINBOW
    }

    public final ModeSetting<RenderMode> renderMode;
    public final ModeSetting<ColorMode> colorMode;

    public final BooleanSetting chests;
    public final BooleanSetting mergeDoubleChests;
    public final BooleanSetting shulkers;
    public final BooleanSetting useShulkerDyeColor;
    public final BooleanSetting droppers;
    public final BooleanSetting enderChests;
    public final BooleanSetting barrels;

    public final ColorSetting chestColor;
    public final ColorSetting shulkerColor;
    public final ColorSetting dropperColor;
    public final ColorSetting enderChestColor;
    public final ColorSetting barrelColor;
    public final ColorSetting unifiedColor;
    public final ColorSetting farColor;
    public final NumberSetting rainbowSpeed;

    public final NumberSetting outlineOpacity;
    public final NumberSetting fillOpacity;
    public final NumberSetting lineWidth;
    public final NumberSetting boxShrink;
    public final BooleanSetting throughWalls;
    public final NumberSetting pulseSpeed;
    public final NumberSetting maxRange;

    public final BooleanSetting tracers;
    public final NumberSetting tracerOpacity;

    private volatile int lastFoundCount = 0;

    public StorageFinderModule() {
        super(
                "storagefinder",
                "StorageFinder",
                "Highlights chests, shulker boxes, and droppers with customizable colors, modes, and opacity.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "How storage blocks are drawn in the world.", "Mode", RenderMode.BOTH);
        colorMode = modeSetting("color_mode", "Color Mode", "Coloring strategy for highlighted storage.", "Mode", ColorMode.PER_TYPE);

        chests = boolSetting("chests", "Chests", "Highlight regular and trapped chests.", "Targets", true);
        mergeDoubleChests = boolSetting("merge_double_chests", "Merge Double Chests", "Draw double chests as one continuous 2x1 box.", "Targets", true)
                .visibleWhen(chests::get);
        shulkers = boolSetting("shulkers", "Shulker Boxes", "Highlight all shulker boxes.", "Targets", true);
        useShulkerDyeColor = boolSetting("shulker_dye_color", "Use Shulker Dye Color", "Match each shulker highlight to its dye color.", "Targets", false)
                .visibleWhen(() -> shulkers.get() && colorMode.get() == ColorMode.PER_TYPE);
        droppers = boolSetting("droppers", "Droppers", "Highlight dropper blocks.", "Targets", true);
        enderChests = boolSetting("ender_chests", "Ender Chests", "Also highlight ender chests.", "Targets", false);
        barrels = boolSetting("barrels", "Barrels", "Also highlight barrels.", "Targets", false);

        chestColor = colorSetting("chest_color", "Chest Color", "Highlight color for chests.", "Colors", 0xF5A623)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && chests.get());
        shulkerColor = colorSetting("shulker_color", "Shulker Color", "Highlight color for shulker boxes.", "Colors", 0xC06CFF)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && shulkers.get() && !useShulkerDyeColor.get());
        dropperColor = colorSetting("dropper_color", "Dropper Color", "Highlight color for droppers.", "Colors", 0x38BDF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && droppers.get());
        enderChestColor = colorSetting("ender_chest_color", "Ender Chest Color", "Highlight color for ender chests.", "Colors", 0x10B981)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && enderChests.get());
        barrelColor = colorSetting("barrel_color", "Barrel Color", "Highlight color for barrels.", "Colors", 0xD97706)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && barrels.get());
        unifiedColor = colorSetting("unified_color", "Primary / Near Color", "Color for unified mode or nearby storage in distance mode.", "Colors", 0x60A5FA)
                .visibleWhen(() -> colorMode.get() == ColorMode.UNIFIED || colorMode.get() == ColorMode.DISTANCE);
        farColor = colorSetting("far_color", "Far Color", "Color for distant storage in distance mode.", "Colors", 0xEF4444)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Transparency of the highlight outline.", "Appearance", 92, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Transparency of the shaded box fill.", "Appearance", 24, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of outline strokes.", "Appearance", 2.0, 1.0, 5.0, 0.25, 2, "px");
        boxShrink = numSetting("box_shrink", "Box Inset", "Slightly shrink boxes inward for a clean border.", "Appearance", 0.01, 0.0, 0.15, 0.01, 2, "");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render highlights visible through terrain.", "Appearance", true);
        pulseSpeed = numSetting("pulse_speed", "Pulse Speed", "Breathing animation speed in Pulse mode.", "Appearance", 1.2, 0.2, 4.0, 0.1, 1, "x")
                .visibleWhen(() -> renderMode.get() == RenderMode.PULSE);
        maxRange = numSetting("max_range", "Max Range", "Maximum detection distance in blocks.", "Appearance", 128, 16, 256, 8, 0, "m");

        tracers = boolSetting("tracers", "Tracers", "Draw subtle lines toward found storage blocks.", "Tracers", false);
        tracerOpacity = numSetting("tracer_opacity", "Tracer Opacity", "Opacity of tracer lines.", "Tracers", 65, 5, 100, 1, 0, "%")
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
