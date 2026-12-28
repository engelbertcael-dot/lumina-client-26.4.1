package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;
import com.lumina.client.world.WorldDiscoveryCache;

public class StorageFinderModule extends Module {
    public enum RenderMode {
        BOTH,
        OUTLINE,
        FILL,
        CORNERS,
        PULSE,
        FLAT,
        BEACON
    }

    public enum ColorMode {
        PER_TYPE,
        UNIFIED,
        DISTANCE,
        RAINBOW
    }

    public final ModeSetting<RenderMode> renderMode;
    public final ModeSetting<ColorMode> colorMode;

    // Targets
    public final BooleanSetting chests;
    public final BooleanSetting mergeDoubleChests;
    public final BooleanSetting shulkers;
    public final BooleanSetting useShulkerDyeColor;
    public final BooleanSetting droppers;
    public final BooleanSetting dispensers;
    public final BooleanSetting hoppers;
    public final BooleanSetting enderChests;
    public final BooleanSetting barrels;
    public final BooleanSetting furnaces;
    public final BooleanSetting crafters;

    // Above Ground / Surface Projection
    public final BooleanSetting surfaceLocator;
    public final BooleanSetting surfaceBeams;
    public final BooleanSetting surfaceRings;
    public final BooleanSetting surfaceDepthTags;
    public final NumberSetting surfaceBeamHeight;
    public final BooleanSetting onlyUnderground;
    public final NumberSetting minUndergroundDepth;
    public final BooleanSetting horizontalRange;

    // Long Range & Discovery
    public final NumberSetting maxRange;
    public final BooleanSetting rememberUnloaded;
    public final BooleanSetting distanceScaling;
    public final BooleanSetting skyBeams;
    public final NumberSetting beamHeight;
    public final BooleanSetting showLabels;
    public final NumberSetting labelMinDistance;

    // Stash / Cluster Locator
    public final BooleanSetting highlightStashes;
    public final NumberSetting stashMinCount;
    public final BooleanSetting stashAlerts;
    public final ColorSetting stashColor;

    // Colors
    public final ColorSetting chestColor;
    public final ColorSetting shulkerColor;
    public final ColorSetting dropperColor;
    public final ColorSetting dispenserColor;
    public final ColorSetting hopperColor;
    public final ColorSetting enderChestColor;
    public final ColorSetting barrelColor;
    public final ColorSetting furnaceColor;
    public final ColorSetting crafterColor;
    public final ColorSetting unifiedColor;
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

    private volatile int lastFoundCount = 0;

    public StorageFinderModule() {
        super(
                "storagefinder",
                "StorageFinder",
                "Long-range storage & stash locator for chests, shulkers, droppers, and more with persistent chunk memory.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "How storage blocks are drawn in the world.", "Mode", RenderMode.BOTH);
        colorMode = modeSetting("color_mode", "Color Mode", "Coloring strategy for highlighted storage.", "Mode", ColorMode.PER_TYPE);

        // Targets
        chests = boolSetting("chests", "Chests", "Highlight regular and trapped chests.", "Targets", true);
        mergeDoubleChests = boolSetting("merge_double_chests", "Merge Double Chests", "Draw double chests as one continuous 2x1 box.", "Targets", true)
                .visibleWhen(chests::get);
        shulkers = boolSetting("shulkers", "Shulker Boxes", "Highlight all shulker boxes.", "Targets", true);
        useShulkerDyeColor = boolSetting("shulker_dye_color", "Use Shulker Dye Color", "Match each shulker highlight to its dye color.", "Targets", false)
                .visibleWhen(() -> shulkers.get() && colorMode.get() == ColorMode.PER_TYPE);
        droppers = boolSetting("droppers", "Droppers", "Highlight dropper blocks.", "Targets", true);
        dispensers = boolSetting("dispensers", "Dispensers", "Also highlight dispensers.", "Targets", false);
        hoppers = boolSetting("hoppers", "Hoppers", "Also highlight hoppers.", "Targets", false);
        enderChests = boolSetting("ender_chests", "Ender Chests", "Also highlight ender chests.", "Targets", false);
        barrels = boolSetting("barrels", "Barrels", "Also highlight barrels.", "Targets", false);
        furnaces = boolSetting("furnaces", "Furnaces", "Also highlight furnaces, blast furnaces, and smokers.", "Targets", false);
        crafters = boolSetting("crafters", "Crafters", "Also highlight auto-crafters.", "Targets", false);

        // Above Ground / Surface Locator
        surfaceLocator = boolSetting("surface_locator", "Above-Ground Locator", "Project buried underground chests, shulkers, droppers & stashes straight up to the surface.", "Above Ground", true);
        surfaceBeams = boolSetting("surface_beams", "Sky-Piercing Beams", "Draw beams from buried storage all the way through the ground up into the sky.", "Above Ground", true)
                .visibleWhen(surfaceLocator::get);
        surfaceRings = boolSetting("surface_rings", "Surface Dig Rings", "Draw glowing target rings directly on the surface above buried storage.", "Above Ground", true)
                .visibleWhen(surfaceLocator::get);
        surfaceDepthTags = boolSetting("surface_tags", "Surface Depth Tags", "Show floating surface labels with storage type & exact depth below ground.", "Above Ground", true)
                .visibleWhen(surfaceLocator::get);
        surfaceBeamHeight = numSetting("surface_beam_h", "Above-Surface Height", "How high above the ground surface beams extend into the sky.", "Above Ground", 48, 8, 160, 4, 0, "m")
                .visibleWhen(() -> surfaceLocator.get() && surfaceBeams.get());
        onlyUnderground = boolSetting("ignore_above_ground", "Ignore Above Ground", "Do not highlight above-ground/surface storage; only highlight buried underground storage.", "Above Ground", true);
        minUndergroundDepth = numSetting("min_depth", "Min Depth Underground", "Minimum blocks below surface terrain required to count as underground storage.", "Above Ground", 6, 2, 120, 1, 0, "m")
                .visibleWhen(onlyUnderground::get);
        horizontalRange = boolSetting("horizontal_range", "Horizontal (XZ) Range", "Measure range horizontally so high-altitude Elytra flying still spots bedrock-level storage.", "Above Ground", true);

        // Long Range
        maxRange = numSetting("max_range", "Max Range", "Maximum locator range in blocks (works with persistent memory).", "Long Range", 512, 32, 2048, 16, 0, "m");
        rememberUnloaded = boolSetting("remember_unloaded", "Remember Unloaded", "Keep tracking discovered storage even after chunks unload.", "Long Range", true);
        distanceScaling = boolSetting("distance_scaling", "Distance Boost", "Automatically enlarge distant highlights so they stay visible far away.", "Long Range", true);
        skyBeams = boolSetting("sky_beams", "Sky Beams", "Project vertical sky beams above highlighted storage blocks.", "Long Range", false);
        beamHeight = numSetting("beam_height", "Beam Height", "Vertical height of storage & stash beams.", "Long Range", 72, 16, 192, 8, 0, "m");
        showLabels = boolSetting("show_labels", "3D Distance Labels", "Show floating type & distance tags above distant storage.", "Long Range", false);
        labelMinDistance = numSetting("label_min_dist", "Label Min Distance", "Only show 3D labels beyond this distance to keep close views clean.", "Long Range", 24, 0, 256, 4, 0, "m")
                .visibleWhen(showLabels::get);

        // Stash Detection
        highlightStashes = boolSetting("highlight_stashes", "Stash Beams & Tags", "Automatically mark clusters of storage with a tall beacon & count tag.", "Stashes", true);
        beamHeight.visibleWhen(() -> skyBeams.get() || highlightStashes.get() || renderMode.get() == RenderMode.BEACON);
        stashMinCount = numSetting("stash_min_count", "Stash Min Blocks", "Minimum nearby storage blocks required to mark a stash.", "Stashes", 4, 2, 20, 1, 0, "");
        stashAlerts = boolSetting("stash_alerts", "Stash Chat Alerts", "Notify in chat with coordinates when a storage stash is found.", "Stashes", true);
        stashColor = colorSetting("stash_color", "Stash Beacon Color", "Color for stash cluster beams and floating tags.", "Stashes", 0xF43F5E)
                .visibleWhen(highlightStashes::get);

        // Colors
        chestColor = colorSetting("chest_color", "Chest Color", "Highlight color for chests.", "Colors", 0xF5A623)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && chests.get());
        shulkerColor = colorSetting("shulker_color", "Shulker Color", "Highlight color for shulker boxes.", "Colors", 0xC06CFF)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && shulkers.get() && !useShulkerDyeColor.get());
        dropperColor = colorSetting("dropper_color", "Dropper Color", "Highlight color for droppers.", "Colors", 0x38BDF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && droppers.get());
        dispenserColor = colorSetting("dispenser_color", "Dispenser Color", "Highlight color for dispensers.", "Colors", 0x60A5FA)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && dispensers.get());
        hopperColor = colorSetting("hopper_color", "Hopper Color", "Highlight color for hoppers.", "Colors", 0x94A3B8)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && hoppers.get());
        enderChestColor = colorSetting("ender_chest_color", "Ender Chest Color", "Highlight color for ender chests.", "Colors", 0x10B981)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && enderChests.get());
        barrelColor = colorSetting("barrel_color", "Barrel Color", "Highlight color for barrels.", "Colors", 0xD97706)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && barrels.get());
        furnaceColor = colorSetting("furnace_color", "Furnace Color", "Highlight color for furnaces.", "Colors", 0xFB7185)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && furnaces.get());
        crafterColor = colorSetting("crafter_color", "Crafter Color", "Highlight color for crafters.", "Colors", 0xA3E635)
                .visibleWhen(() -> colorMode.get() == ColorMode.PER_TYPE && crafters.get());
        unifiedColor = colorSetting("unified_color", "Primary / Near Color", "Color for unified mode or nearby storage in distance mode.", "Colors", 0x60A5FA)
                .visibleWhen(() -> colorMode.get() == ColorMode.UNIFIED || colorMode.get() == ColorMode.DISTANCE);
        farColor = colorSetting("far_color", "Far Color", "Color for distant storage in distance mode.", "Colors", 0xEF4444)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        // Appearance
        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Transparency of the highlight outline.", "Appearance", 92, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Transparency of the shaded box fill.", "Appearance", 24, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of outline strokes.", "Appearance", 2.0, 1.0, 5.0, 0.25, 2, "px");
        boxShrink = numSetting("box_shrink", "Box Inset", "Slightly shrink boxes inward for a clean border.", "Appearance", 0.01, 0.0, 0.15, 0.01, 2, "");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render highlights visible through terrain.", "Appearance", true);
        pulseSpeed = numSetting("pulse_speed", "Pulse Speed", "Breathing animation speed in Pulse mode.", "Appearance", 1.2, 0.2, 4.0, 0.1, 1, "x")
                .visibleWhen(() -> renderMode.get() == RenderMode.PULSE);

        // Tracers
        tracers = boolSetting("tracers", "Tracers", "Draw subtle lines toward found storage blocks.", "Tracers", false);
        tracerOpacity = numSetting("tracer_opacity", "Tracer Opacity", "Opacity of tracer lines.", "Tracers", 65, 5, 100, 1, 0, "%")
                .visibleWhen(tracers::get);
    }

    public boolean isKindEnabled(WorldDiscoveryCache.StorageKind kind) {
        return switch (kind) {
            case CHEST -> chests.get();
            case SHULKER -> shulkers.get();
            case DROPPER -> droppers.get();
            case DISPENSER -> dispensers.get();
            case HOPPER -> hoppers.get();
            case ENDER_CHEST -> enderChests.get();
            case BARREL -> barrels.get();
            case FURNACE -> furnaces.get();
            case CRAFTER -> crafters.get();
        };
    }

    public int getColorForKind(WorldDiscoveryCache.StorageKind kind) {
        return switch (kind) {
            case CHEST -> chestColor.getRgb();
            case SHULKER -> shulkerColor.getRgb();
            case DROPPER -> dropperColor.getRgb();
            case DISPENSER -> dispenserColor.getRgb();
            case HOPPER -> hopperColor.getRgb();
            case ENDER_CHEST -> enderChestColor.getRgb();
            case BARREL -> barrelColor.getRgb();
            case FURNACE -> furnaceColor.getRgb();
            case CRAFTER -> crafterColor.getRgb();
        };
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
