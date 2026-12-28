package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;

public class SoundFinderModule extends Module {
    public enum RenderMode {
        SONAR,
        BOTH,
        BOX,
        BEACON,
        PULSE
    }

    public enum ColorMode {
        BY_CATEGORY,
        UNIFIED,
        DISTANCE,
        RAINBOW
    }

    public enum SoundCategory {
        PLAYER("Player"),
        BASE("Base"),
        GLOBAL("Event"),
        FARM("Farm");

        public final String label;

        SoundCategory(String label) {
            this.label = label;
        }
    }

    public final ModeSetting<RenderMode> renderMode;
    public final ModeSetting<ColorMode> colorMode;

    // Detection Targets
    public final BooleanSetting detectPlayers;
    public final BooleanSetting detectBases;
    public final BooleanSetting detectGlobalEvents;
    public final BooleanSetting detectFarms;
    public final BooleanSetting ignoreSelf;
    public final NumberSetting selfIgnoreRadius;

    // Tracking & Hotspots
    public final NumberSetting pingDuration;
    public final BooleanSetting rememberBaseHotspots;
    public final NumberSetting baseHotspotThreshold;
    public final NumberSetting maxRange;
    public final BooleanSetting skyBeams;
    public final NumberSetting beamHeight;
    public final BooleanSetting showLabels;
    public final BooleanSetting chatAlerts;

    // Colors
    public final ColorSetting playerColor;
    public final ColorSetting baseColor;
    public final ColorSetting globalColor;
    public final ColorSetting farmColor;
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

    private volatile int activePingCount = 0;
    private volatile int hotspotCount = 0;

    public SoundFinderModule() {
        super(
                "soundfinder",
                "SoundFinder",
                "Acoustic radar that detects nearby players, active bases, redstone, portals, and loud events by sound.",
                Category.FINDERS,
                true
        );

        renderMode = modeSetting("render_mode", "Render Mode", "Visual style for detected sound locations.", "Mode", RenderMode.SONAR);
        colorMode = modeSetting("color_mode", "Color Mode", "Coloring strategy for sound pings and hotspots.", "Mode", ColorMode.BY_CATEGORY);

        // Targets
        detectPlayers = boolSetting("detect_players", "Player Sounds", "Detect footsteps, mining, eating, combat, elytra, pearls, and rockets.", "Targets", true);
        detectBases = boolSetting("detect_bases", "Base & Redstone Sounds", "Detect chests, doors, pistons, portals, beacons, furnaces, and workstations.", "Targets", true);
        detectGlobalEvents = boolSetting("detect_global", "Loud & Global Events", "Detect explosions, thunder, end portals, raids, withers, and vaults.", "Targets", true);
        detectFarms = boolSetting("detect_farms", "Mob & Villager Farms", "Also detect villagers, golems, and concentrated farm animal sounds.", "Targets", false);
        ignoreSelf = boolSetting("ignore_self", "Ignore Own Sounds", "Filter out sounds originating right next to your own player.", "Targets", true);
        selfIgnoreRadius = numSetting("self_radius", "Self Filter Radius", "Ignore sounds within this distance of your body.", "Targets", 4.5, 1.0, 12.0, 0.5, 1, "m")
                .visibleWhen(ignoreSelf::get);

        // Tracking & Hotspots
        pingDuration = numSetting("ping_duration", "Ping Duration", "Seconds each detected sound marker stays visible.", "Tracking", 18, 3, 120, 1, 0, "s");
        rememberBaseHotspots = boolSetting("remember_hotspots", "Base Sound Hotspots", "Remember areas with repeated base sounds even after they stop.", "Tracking", true);
        baseHotspotThreshold = numSetting("hotspot_threshold", "Hotspot Min Sounds", "Number of base sounds in one area needed to lock a persistent hotspot.", "Tracking", 3, 2, 10, 1, 0, "")
                .visibleWhen(rememberBaseHotspots::get);
        maxRange = numSetting("max_range", "Max Range", "Maximum render distance for tracked sound pings & hotspots.", "Tracking", 512, 32, 2048, 16, 0, "m");
        skyBeams = boolSetting("sky_beams", "Sky Beams", "Project vertical beams on detected base hotspots and loud events.", "Tracking", true);
        beamHeight = numSetting("beam_height", "Beam Height", "Vertical height of sound locator beams.", "Tracking", 80, 16, 192, 8, 0, "m")
                .visibleWhen(() -> skyBeams.get() || renderMode.get() == RenderMode.BEACON);
        showLabels = boolSetting("show_labels", "3D Sound Labels", "Show floating sound type & distance labels in the world.", "Tracking", true);
        chatAlerts = boolSetting("chat_alerts", "Chat Alerts", "Send coordinates in chat for player detections, base hotspots, and loud events.", "Tracking", true);

        // Colors
        playerColor = colorSetting("player_color", "Player Sound Color", "Color for detected player activity.", "Colors", 0x38BDF8)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CATEGORY && detectPlayers.get());
        baseColor = colorSetting("base_color", "Base Sound Color", "Color for base, storage, portal, and redstone sounds.", "Colors", 0xF5A623)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CATEGORY && detectBases.get());
        globalColor = colorSetting("global_color", "Global Event Color", "Color for explosions, thunder, bosses, and loud events.", "Colors", 0xFF4D6D)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CATEGORY && detectGlobalEvents.get());
        farmColor = colorSetting("farm_color", "Farm Sound Color", "Color for villagers and mob farm sounds.", "Colors", 0x4ADE80)
                .visibleWhen(() -> colorMode.get() == ColorMode.BY_CATEGORY && detectFarms.get());
        unifiedColor = colorSetting("unified_color", "Primary / Near Color", "Color for unified mode or nearby sounds in distance mode.", "Colors", 0xA855F7)
                .visibleWhen(() -> colorMode.get() == ColorMode.UNIFIED || colorMode.get() == ColorMode.DISTANCE);
        farColor = colorSetting("far_color", "Far Color", "Color for distant sounds in distance mode.", "Colors", 0xEF4444)
                .visibleWhen(() -> colorMode.get() == ColorMode.DISTANCE);
        rainbowSpeed = numSetting("rainbow_speed", "Rainbow Speed", "Speed of rainbow hue cycling.", "Colors", 1.0, 0.2, 5.0, 0.1, 1, "x")
                .visibleWhen(() -> colorMode.get() == ColorMode.RAINBOW);

        // Appearance & Opacity
        outlineOpacity = numSetting("outline_opacity", "Outline Opacity", "Transparency of sonar rings and marker outlines.", "Appearance", 92, 0, 100, 1, 0, "%");
        fillOpacity = numSetting("fill_opacity", "Fill Opacity", "Transparency of marker box fills.", "Appearance", 24, 0, 100, 1, 0, "%");
        lineWidth = numSetting("line_width", "Line Width", "Thickness of sonar rings and outlines.", "Appearance", 2.25, 1.0, 5.0, 0.25, 2, "px");
        throughWalls = boolSetting("through_walls", "Through Walls", "Render sound pings visible through solid terrain.", "Appearance", true);

        // Tracers
        tracers = boolSetting("tracers", "Tracers", "Draw lines pointing to active sound detections & hotspots.", "Tracers", false);
        tracerOpacity = numSetting("tracer_opacity", "Tracer Opacity", "Opacity of sound tracer lines.", "Tracers", 70, 5, 100, 1, 0, "%")
                .visibleWhen(tracers::get);
    }

    public boolean isCategoryEnabled(SoundCategory cat) {
        return switch (cat) {
            case PLAYER -> detectPlayers.get();
            case BASE -> detectBases.get();
            case GLOBAL -> detectGlobalEvents.get();
            case FARM -> detectFarms.get();
        };
    }

    public int getColorForCategory(SoundCategory cat) {
        return switch (cat) {
            case PLAYER -> playerColor.getRgb();
            case BASE -> baseColor.getRgb();
            case GLOBAL -> globalColor.getRgb();
            case FARM -> farmColor.getRgb();
        };
    }

    public void setCounts(int pings, int hotspots) {
        this.activePingCount = pings;
        this.hotspotCount = hotspots;
    }

    @Override
    public String getHudInfo() {
        if (hotspotCount > 0) {
            return activePingCount + " pings • " + hotspotCount + " bases";
        }
        return ModeSetting.formatEnum(renderMode.get()) + " (" + activePingCount + ")";
    }
}
