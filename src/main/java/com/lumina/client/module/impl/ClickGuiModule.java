package com.lumina.client.module.impl;

import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;

public class ClickGuiModule extends Module {
    public enum ThemePreset {
        OBSIDIAN(0x0F1117, 0x161923, 0x1E2230, 0x2A3042, 0xE6E9F2, 0x8C95AA),
        MIDNIGHT(0x0B1020, 0x11182E, 0x1A2340, 0x293556, 0xE8EEFF, 0x8A99BE),
        NORD(0x1E222B, 0x262B36, 0x303645, 0x41495C, 0xECEFF4, 0x9CA6BA),
        ROSE_PINE(0x191724, 0x1F1D2E, 0x26233A, 0x393552, 0xE0DEF4, 0x908CAA),
        SLATE(0x121417, 0x1A1D22, 0x242830, 0x343A46, 0xF1F5F9, 0x94A3B8);

        public final int bgBase;
        public final int bgSidebar;
        public final int bgCard;
        public final int border;
        public final int textPrimary;
        public final int textMuted;

        ThemePreset(int bgBase, int bgSidebar, int bgCard, int border, int textPrimary, int textMuted) {
            this.bgBase = bgBase;
            this.bgSidebar = bgSidebar;
            this.bgCard = bgCard;
            this.border = border;
            this.textPrimary = textPrimary;
            this.textMuted = textMuted;
        }
    }

    public final ModeSetting<ThemePreset> theme;
    public final ColorSetting accentColor;
    public final NumberSetting backgroundOpacity;
    public final BooleanSetting dimWorld;
    public final BooleanSetting smoothAnimations;
    public final BooleanSetting showDescriptions;

    public ClickGuiModule() {
        super(
                "clickgui",
                "ClickGUI",
                "Customize the appearance, theme palette, and accent color of the Lumina interface.",
                Category.CLIENT,
                true,
                false
        );

        theme = modeSetting("theme", "Theme Preset", "Color palette for the ClickGUI panels.", "Theme", ThemePreset.OBSIDIAN);
        accentColor = colorSetting("accent_color", "Accent Color", "Primary accent highlight used across toggles, sliders, and active tabs.", "Theme", 0x6366F1);
        backgroundOpacity = numSetting("bg_opacity", "Panel Opacity", "Opacity of the ClickGUI window surface.", "Theme", 94, 55, 100, 1, 0, "%");
        dimWorld = boolSetting("dim_world", "Backdrop Dim", "Softly dim the game world behind the ClickGUI.", "Behavior", true);
        smoothAnimations = boolSetting("animations", "Smooth Animations", "Enable smooth open transitions and toggle easing.", "Behavior", true);
        showDescriptions = boolSetting("show_descriptions", "Setting Hints", "Display helpful descriptions under each setting.", "Behavior", true);
    }
}
