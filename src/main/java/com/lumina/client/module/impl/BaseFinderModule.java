package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;

public class BaseFinderModule extends Module {
    public enum RenderMode {
        BEACON,
        RINGS,
        BOTH,
        PULSE
    }

    public enum ColorMode {
        BY_CONFIDENCE,
        UNIFIED,
        DISTANCE,
        RAINBOW
    }

    public enum ConfidenceTier {
        POSSIBLE("Possible", 4),
        LIKELY("Likely", 9),
        CONFIRMED("Confirmed", 16);

        public final String label;
        public final int minScore;

        ConfidenceTier(String label, int minScore) {
            this.label = label;
            this.minScore = minScore;
        }

        public static ConfidenceTier fromScore(int score) {
            if (score >= CONFIRMED.minScore) return CONFIRMED;
            if (score >= LIKELY.minScore) return LIKELY;
            return POSSIBLE;
        }
    }

    public enum BaseStatus {
        INTACT("INTACT"),
        LOOTED("LOOTED?"),
        GRIEFED("GRIEFED"),
        NATURAL_HINT("NATURAL CLUE");

        public final String badge;

        BaseStatus(String badge) {
            this.badge = badge;
        }
    }

    public final ModeSetting<RenderMode> renderMode;
    public final ModeSetting<ColorMode> colorMode;

    // Detection Settings
    public final ModeSetting<ConfidenceTier> minConfidence;
    public final BooleanSetting onlyBelowMaxY;
    public final NumberSetting maxYLevel;
    public final NumberSetting minDepthBelowSurface;
    public final BooleanSetting deepBlockScan;
    public final BooleanSetting detectNaturalGrowth;
    public final NumberSetting amethystMaturityPct;
    public final BooleanSetting detectLighting;
    public final BooleanSetting filterNaturalStructures;
    public final BooleanSetting rememberUnloaded;
    public final NumberSetting maxRange;
    public final BooleanSetting horizontalRange;

    // Grief Detection
    public final BooleanSetting detectGriefed;
    public final BooleanSetting hideGriefed;

    // Above-Ground Markers
    public final BooleanSetting surfaceBeams;
    public final NumberSetting aboveSurfaceBeamHeight;
    public final BooleanSetting surfaceRings;
    public final BooleanSetting showEvidenceTags;
    public final BooleanSetting showUndergroundFootprint;
    public final BooleanSetting chatAlerts;

    // Colors
    public final ColorSetting possibleColor;
    public final ColorSetting likelyColor;
    public final ColorSetting confirmedColor;
    public final ColorSetting griefedColor;
    public final ColorSetting naturalClueColor;
    public final ColorSetting unifiedColor;
    public final ColorSetting farColor;
    public final NumberSetting rainbowSpeed;

    // Appearance & Opacity
    public final NumberSetting outlineOpacity;
    public final NumberSetting fillOpacity;
    public final NumberSetting lineWidth;
    public final BooleanSetting throughWalls;

    // Tracers
    public final BooleanSetting tracers;
    public final NumberSetting tracerOpacity;

    private volatile int detectedBaseCount = 0;

    public BaseFinderModule() {
        super(
                "basefinder",
                "BaseFinder",
                "Detects underground bases below Y=0 from above ground, identifies griefed ruins, and tracks natural growth clues like amethyst maturity.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "Visual style for above-ground base markers.", "Mode", RenderMode.BOTH);
        colorMode = modeSetting("color_mode", "Color Mode", "Color bases by status/confidence, distance, rainbow, or one custom color.", "Mode", ColorMode.BY_CONFIDENCE);

        // Detection
        minConfidence = modeSetting("min_confidence", "Min Confidence", "Only mark suspected bases at or above this confidence level.", "Detection", ConfidenceTier.POSSIBLE);
        onlyBelowMaxY = boolSetting("only_below_y", "Only Below Max Y", "Only detect and highlight bases located below the Max Y Level (default Y < 0).", "Detection", true);
        maxYLevel = numSetting("max_y_level", "Max Y Level", "Only highlight bases strictly below this Y coordinate (0 = below Y 0 / deepslate).", "Detection", 0, -60, 320, 1, 0, "")
                .visibleWhen(onlyBelowMaxY::get);
        minDepthBelowSurface = numSetting("min_depth", "Min Depth Underground", "Minimum blocks below surface terrain to count as an underground base.", "Detection", 8, 3, 96, 1, 0, "m");
        deepBlockScan = boolSetting("deep_block_scan", "Deep Block Scan", "Scan underground chunks for Crafting Tables, Beds, Anvils, Portals, Pistons, Observers & Farms.", "Detection", true);
        detectNaturalGrowth = boolSetting("natural_growth", "Natural Growth Clues", "Use amethyst shard/cluster maturity, overgrown kelp/cave vines & dripstone cauldrons to spot player-loaded chunks.", "Detection", true);
        amethystMaturityPct = numSetting("amethyst_maturity", "Amethyst Maturity", "Minimum percentage of mature amethyst clusters in a geode to flag player chunk activity.", "Detection", 65, 45, 95, 5, 0, "%")
                .visibleWhen(detectNaturalGrowth::get);
        detectLighting = boolSetting("detect_lighting", "Player Lighting Clues", "Detect underground lanterns, sea lanterns, froglights, and soul/copper torches.", "Detection", true);
        filterNaturalStructures = boolSetting("filter_natural", "Filter Dungeons & Trials", "Discount natural dungeon/trial-chamber chests unless player-only blocks are present.", "Detection", true);
        rememberUnloaded = boolSetting("remember_unloaded", "Remember Unloaded", "Keep marking discovered underground bases even after chunks unload.", "Detection", true);
        maxRange = numSetting("max_range", "Max Range", "Maximum locator range in blocks.", "Detection", 640, 48, 2048, 16, 0, "m");
        horizontalRange = boolSetting("horizontal_range", "Horizontal (XZ) Range", "Measure range horizontally so high-altitude flight spots deep bases.", "Detection", true);

        // Grief Detection
        detectGriefed = boolSetting("detect_griefed", "Detect Griefed Bases", "Check base rooms for TNT craters, floating blocks, fire, lava floods, and blast-only survivors.", "Grief Detection", true);
        hideGriefed = boolSetting("hide_griefed", "Hide Griefed Bases", "Hide bases flagged as griefed so only intact bases remain marked.", "Grief Detection", false)
                .visibleWhen(detectGriefed::get);

        // Above Ground Markers
        surfaceBeams = boolSetting("surface_beams", "Sky-Piercing Beams", "Project tall vertical beams from underground bases up through the surface.", "Above Ground", true);
        aboveSurfaceBeamHeight = numSetting("beam_height", "Above-Surface Height", "How high above the ground surface base beams extend.", "Above Ground", 72, 16, 192, 8, 0, "m")
                .visibleWhen(() -> surfaceBeams.get() || renderMode.get() == RenderMode.BEACON || renderMode.get() == RenderMode.BOTH);
        surfaceRings = boolSetting("surface_rings", "Surface Bullseye Rings", "Draw concentric target rings on the ground surface directly over suspected bases.", "Above Ground", true);
        showEvidenceTags = boolSetting("evidence_tags", "Surface Evidence Tags", "Show floating status (INTACT / GRIEFED), depth, distance & clue summary above the surface.", "Above Ground", true);
        showUndergroundFootprint = boolSetting("underground_box", "Underground Footprint", "Draw a 3D bounding box around the underground base room below ground.", "Above Ground", true);
        chatAlerts = boolSetting("chat_alerts", "Chat Alerts", "Notify in chat with coordinates, grief status & clues when a base is found.", "Above Ground", true);

        // Colors
        possibleColor = colorSetting("possible_color", "Possible Base Color", "Color for low-to-medium confidence intact bases.", "Colors", 0xFACC15)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CONFIDENCE);
        likelyColor = colorSetting("likely_color", "Likely Base Color", "Color for strong intact underground bases.", "Colors", 0xFB923C)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CONFIDENCE);
        confirmedColor = colorSetting("confirmed_color", "Confirmed Base Color", "Color for high-confidence intact player bases.", "Colors", 0xF43F5E)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CONFIDENCE);
        griefedColor = colorSetting("griefed_color", "Griefed Base Color", "Distinct color used for bases detected as griefed/destroyed.", "Colors", 0x94A3B8)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CONFIDENCE && detectGriefed.get());
        naturalClueColor = colorSetting("natural_clue_color", "Natural Clue Color", "Color for chunks flagged by amethyst growth or overgrown cave plants.", "Colors", 0x38BDF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CONFIDENCE && detectNaturalGrowth.get());
        unifiedColor = colorSetting("unified_color", "Primary / Near Color", "Color for unified mode or nearby bases in distance mode.", "Colors", 0xF43F5E)
                .visibleWhen(() -> colorMode.get() == ColorMode.UNIFIED || colorMode.get() == ColorMode.DISTANCE);
        farColor = colorSetting("far_color", "Far Color", "Color for distant bases in distance mode.", "Colors", 0x818CF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        // Appearance & Opacity
        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Opacity of surface rings, beams, and footprint edges.", "Appearance", 94, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Opacity of beam and underground footprint fill.", "Appearance", 24, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of rings and outlines.", "Appearance", 2.5, 1.0, 5.0, 0.25, 2, "px");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render underground footprint and lower beam sections through terrain.", "Appearance", true);

        // Tracers
        tracers = boolSetting("tracers", "Tracers", "Draw lines pointing toward suspected underground bases.", "Tracers", false);
        tracerOpacity = numSetting("tracer_opacity", "Tracer Opacity", "Opacity of base tracer lines.", "Tracers", 75, 5, 100, 1, 0, "%")
                .visibleWhen(tracers::get);
    }

    public int getColorForBase(ConfidenceTier tier, BaseStatus status) {
        if (status == BaseStatus.GRIEFED) {
            return griefedColor.getRgb();
        }
        if (status == BaseStatus.NATURAL_HINT) {
            return naturalClueColor.getRgb();
        }
        return switch (tier) {
            case POSSIBLE -> possibleColor.getRgb();
            case LIKELY -> likelyColor.getRgb();
            case CONFIRMED -> confirmedColor.getRgb();
        };
    }

    public void setDetectedBaseCount(int count) {
        this.detectedBaseCount = count;
    }

    public int getDetectedBaseCount() {
        return detectedBaseCount;
    }

    @Override
    public String getHudInfo() {
        return detectedBaseCount + (detectedBaseCount == 1 ? " base" : " bases");
    }
}
