package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.NumberSetting;

public class HudModule extends Module {
    public final BooleanSetting showWatermark;
    public final BooleanSetting showActiveModules;
    public final BooleanSetting showLiveCounts;
    public final NumberSetting backgroundOpacity;

    public HudModule() {
        super(
                "hud",
                "HUD Overlay",
                "Displays a minimal watermark and active finder counters in the corner of your screen.",
                Category.VISUALS,
                true
        );

        showWatermark = boolSetting("watermark", "Watermark", "Show the Lumina Client pill in the top-left corner.", "Elements", true);
        showActiveModules = boolSetting("active_modules", "Active Modules", "List enabled finder modules in the top-right corner.", "Elements", true);
        showLiveCounts = boolSetting("live_counts", "Live Block Counts", "Include real-time highlighted block counts next to active finders.", "Elements", true)
                .visibleWhen(showActiveModules::get);
        backgroundOpacity = numSetting("bg_opacity", "Pill Opacity", "Background opacity of HUD badges.", "Appearance", 78, 0, 100, 2, 0, "%");
    }
}
