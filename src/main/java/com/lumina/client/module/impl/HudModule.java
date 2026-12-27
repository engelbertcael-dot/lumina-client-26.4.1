package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.NumberSetting;

public class HudModule extends Module {
    public final BooleanSetting showWatermark;
    public final BooleanSetting showActiveModules;
    public final BooleanSetting showLiveCounts;
    public final BooleanSetting showNearestRadar;
    public final NumberSetting backgroundOpacity;

    public HudModule() {
        super(
                "hud",
                "HUD Overlay",
                "Displays a minimal watermark, active finder counters, and a directional nearest-target radar.",
                Category.VISUALS,
                true
        );

        showWatermark = boolSetting("watermark", "Watermark", "Show the Lumina Client pill in the top-left corner.", "Elements", true);
        showActiveModules = boolSetting("active_modules", "Active Modules", "List enabled finder modules in the top-right corner.", "Elements", true);
        showLiveCounts = boolSetting("live_counts", "Live Block Counts", "Include real-time highlighted block counts next to active finders.", "Elements", true)
                .visibleWhen(showActiveModules::get);
        showNearestRadar = boolSetting("nearest_radar", "Nearest Target Radar", "Show direction, distance, and coordinates to the closest storage, stash, and spawner.", "Elements", true);
        backgroundOpacity = numSetting("bg_opacity", "Pill Opacity", "Background opacity of HUD badges.", "Appearance", 80, 0, 100, 2, 0, "%");
    }
}
