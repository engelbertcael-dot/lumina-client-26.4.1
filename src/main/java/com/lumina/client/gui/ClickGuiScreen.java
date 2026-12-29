package com.lumina.client.gui;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.Category;
import com.lumina.client.module.Module;
import com.lumina.client.module.impl.ClickGuiModule;
import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;
import com.lumina.client.setting.Setting;
import com.lumina.client.util.ColorUtil;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ClickGuiScreen extends Screen {
    private static final int TITLE_BAR_H = 34;
    private static final int SIDEBAR_W = 124;
    private static final int MODULE_COL_W = 176;
    private static final int WINDOW_RADIUS = 8;

    private static final int[] COLOR_PRESETS = {
            0xF5A623, // Gold
            0xFF4D6D, // Coral
            0xC06CFF, // Amethyst
            0x38BDF8, // Sky
            0x10B981, // Emerald
            0x6366F1, // Indigo
            0xFB923C, // Amber
            0xF8FAFC  // Pearl
    };

    private int winX = -1;
    private int winY = -1;
    private int winW = 580;
    private int winH = 368;

    private boolean draggingWindow = false;
    private int dragOffsetX = 0;
    private int dragOffsetY = 0;

    private Category activeCategory = null; // null = All
    private Module selectedModule = null;
    private String searchQuery = "";
    private boolean searchFocused = false;

    private double moduleScroll = 0.0;
    private double maxModuleScroll = 0.0;
    private double settingsScroll = 0.0;
    private double maxSettingsScroll = 0.0;

    private Module listeningBindModule = null;

    // Interactive dragging states
    private NumberSetting draggingSlider = null;
    private int draggingSliderX = 0;
    private int draggingSliderW = 1;

    private ColorSetting draggingSvColor = null;
    private int svBoxX, svBoxY, svBoxW, svBoxH;
    private float draggingHue = 0.0f;

    private ColorSetting draggingHueColor = null;
    private int hueBarX, hueBarW;

    private final Set<String> expandedColorPickers = new HashSet<>();
    private final Map<String, Float> toggleAnimations = new HashMap<>();
    private final Map<String, Float> colorHueMemory = new HashMap<>();

    private long openedAtMs = System.currentTimeMillis();
    private long lastFrameMs = System.currentTimeMillis();
    private long savedBannerUntilMs = 0L;

    // Cached layout hitboxes for clean click handling
    private record HitRect(int x, int y, int w, int h, Runnable onLeftClick, Runnable onRightClick) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record SliderZone(NumberSetting setting, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record SvZone(ColorSetting setting, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private record HueZone(ColorSetting setting, int x, int y, int w, int h) {
        boolean contains(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    private final List<HitRect> hitRects = new ArrayList<>();
    private final List<SliderZone> sliderZones = new ArrayList<>();
    private final List<SvZone> svZones = new ArrayList<>();
    private final List<HueZone> hueZones = new ArrayList<>();

    private int searchBoxX, searchBoxY, searchBoxW, searchBoxH;
    private int moduleListX, moduleListY, moduleListW, moduleListH;
    private int settingsX, settingsY, settingsW, settingsH;

    public ClickGuiScreen() {
        super(Component.literal("Lumina Client"));
        List<Module> modules = LuminaClient.getInstance().getModuleManager().getModules();
        if (!modules.isEmpty()) {
            this.selectedModule = modules.getFirst();
        }
    }

    @Override
    protected void init() {
        super.init();
        openedAtMs = System.currentTimeMillis();
        lastFrameMs = openedAtMs;

        winW = Math.min(588, Math.max(460, this.width - 36));
        winH = Math.min(376, Math.max(270, this.height - 36));

        int savedX = LuminaClient.getInstance().getConfigManager().getGuiX();
        int savedY = LuminaClient.getInstance().getConfigManager().getGuiY();
        if (winX < 0 || winY < 0) {
            if (savedX >= 0 && savedY >= 0) {
                winX = savedX;
                winY = savedY;
            } else {
                winX = (this.width - winW) / 2;
                winY = (this.height - winH) / 2;
            }
        }
        clampWindowPosition();
    }

    private void clampWindowPosition() {
        winX = Math.clamp(winX, 8, Math.max(8, this.width - winW - 8));
        winY = Math.clamp(winY, 8, Math.max(8, this.height - winH - 8));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        ClickGuiModule guiMod = LuminaClient.getInstance().getClickGuiModule();
        if (guiMod != null && guiMod.dimWorld.get()) {
            float alpha = 0.42f * openProgress();
            graphics.fill(0, 0, this.width, this.height, ColorUtil.withAlpha(0x07090F, alpha));
        }
    }

    private float openProgress() {
        ClickGuiModule guiMod = LuminaClient.getInstance().getClickGuiModule();
        if (guiMod == null || !guiMod.smoothAnimations.get()) return 1.0f;
        float t = Math.clamp((System.currentTimeMillis() - openedAtMs) / 140.0f, 0.0f, 1.0f);
        // Smooth ease-out cubic
        float inv = 1.0f - t;
        return 1.0f - inv * inv * inv;
    }

    private float stepToggleAnim(String key, boolean enabled, float dtSec) {
        float target = enabled ? 1.0f : 0.0f;
        ClickGuiModule guiMod = LuminaClient.getInstance().getClickGuiModule();
        if (guiMod == null || !guiMod.smoothAnimations.get()) {
            toggleAnimations.put(key, target);
            return target;
        }
        float current = toggleAnimations.getOrDefault(key, target);
        float speed = Math.min(1.0f, dtSec * 14.0f);
        float next = current + (target - current) * speed;
        if (Math.abs(target - next) < 0.005f) next = target;
        toggleAnimations.put(key, next);
        return next;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g) {
        long now = System.currentTimeMillis();
        float dtSec = Math.clamp((now - lastFrameMs) / 1000.0f, 0.001f, 0.05f);
        lastFrameMs = now;

        hitRects.clear();
        sliderZones.clear();
        svZones.clear();
        hueZones.clear();

        ClickGuiModule guiMod = LuminaClient.getInstance().getClickGuiModule();
        ClickGuiModule.ThemePreset theme = guiMod.theme.get();
        int accent = guiMod.accentColor.getRgb();
        float open = openProgress();
        float baseAlpha = (guiMod.backgroundOpacity.getFloat() / 100.0f) * open;

        int mx = g.mouseX();
        int my = g.mouseY();

        // Subtle vertical slide on open
        int animOffsetY = Math.round((1.0f - open) * 10.0f);
        int wx = winX;
        int wy = winY + animOffsetY;

        // Soft drop shadow + window frame
        UiDraw.drawShadow(g, wx, wy, winW, winH, WINDOW_RADIUS, 7);
        UiDraw.fillRounded(g, wx, wy, winW, winH, WINDOW_RADIUS, ColorUtil.withAlpha(theme.bgBase, baseAlpha));
        UiDraw.outlineRounded(g, wx, wy, winW, winH, WINDOW_RADIUS, ColorUtil.withAlpha(theme.border, 0.92f * open));

        // Top subtle accent glow line
        g.fill(wx + WINDOW_RADIUS, wy, wx + winW - WINDOW_RADIUS, wy + 1, ColorUtil.withAlpha(accent, 0.72f * open));

        // 1. Title Bar
        renderTitleBar(g, wx, wy, theme, accent, open, mx, my);

        int contentY = wy + TITLE_BAR_H;
        int contentH = winH - TITLE_BAR_H;

        // Divider under title bar
        g.fill(wx + 1, contentY, wx + winW - 1, contentY + 1, ColorUtil.withAlpha(theme.border, 0.75f * open));

        // 2. Left Navigation Sidebar
        int sidebarX = wx + 1;
        int sidebarY = contentY + 1;
        int sidebarH = contentH - 2;
        g.fill(sidebarX, sidebarY, sidebarX + SIDEBAR_W, sidebarY + sidebarH, ColorUtil.withAlpha(theme.bgSidebar, Math.min(1.0f, baseAlpha * 0.96f)));
        g.fill(sidebarX + SIDEBAR_W, sidebarY, sidebarX + SIDEBAR_W + 1, sidebarY + sidebarH, ColorUtil.withAlpha(theme.border, 0.65f * open));
        renderSidebar(g, sidebarX, sidebarY, SIDEBAR_W, sidebarH, theme, accent, open, mx, my);

        // 3. Middle Module Column
        moduleListX = sidebarX + SIDEBAR_W + 1;
        moduleListY = sidebarY;
        moduleListW = MODULE_COL_W;
        moduleListH = sidebarH;
        g.fill(moduleListX + moduleListW, sidebarY, moduleListX + moduleListW + 1, sidebarY + sidebarH, ColorUtil.withAlpha(theme.border, 0.65f * open));
        renderModuleColumn(g, moduleListX, moduleListY, moduleListW, moduleListH, theme, accent, open, dtSec, mx, my);

        // 4. Right Settings Inspector
        settingsX = moduleListX + moduleListW + 1;
        settingsY = sidebarY;
        settingsW = (wx + winW - 1) - settingsX;
        settingsH = sidebarH;
        renderSettingsInspector(g, settingsX, settingsY, settingsW, settingsH, theme, accent, open, dtSec, mx, my);
    }

    private void renderTitleBar(GuiGraphicsExtractor g, int wx, int wy, ClickGuiModule.ThemePreset theme, int accent, float open, int mx, int my) {
        // Accent badge square
        int badgeX = wx + 12;
        int badgeY = wy + 9;
        UiDraw.fillRounded(g, badgeX, badgeY, 16, 16, 4, ColorUtil.withAlpha(accent, open));
        g.centeredText(font, "L", badgeX + 8, badgeY + 4, ColorUtil.withAlpha(0xFFFFFF, open));

        // Brand title
        g.text(font, "LUMINA", badgeX + 22, wy + 10, ColorUtil.withAlpha(theme.textPrimary, open), false);
        int titleEnd = badgeX + 22 + font.width("LUMINA") + 6;

        // Version pill
        String verText = "2.8 • 26.4.1";
        int verW = font.width(verText) + 10;
        UiDraw.fillRounded(g, titleEnd, wy + 10, verW, 14, 4, ColorUtil.withAlpha(accent, 0.18f * open));
        UiDraw.outlineRounded(g, titleEnd, wy + 10, verW, 14, 4, ColorUtil.withAlpha(accent, 0.42f * open));
        g.text(font, verText, titleEnd + 5, wy + 13, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.35f), open), false);

        // Active modules badge
        long activeCount = LuminaClient.getInstance().getModuleManager().getModules().stream()
                .filter(m -> m.isToggleable() && m.isEnabled()).count();
        String activeText = activeCount + " Active";
        int activeW = font.width(activeText) + 14;
        int activeX = titleEnd + verW + 8;
        UiDraw.fillRounded(g, activeX, wy + 10, activeW, 14, 4, ColorUtil.withAlpha(theme.bgCard, 0.85f * open));
        g.fill(activeX + 5, wy + 15, activeX + 8, wy + 18, ColorUtil.withAlpha(0x22C55E, open));
        g.text(font, activeText, activeX + 11, wy + 13, ColorUtil.withAlpha(theme.textMuted, open), false);

        // Right-side controls: Save & Close
        int closeW = 20;
        int closeH = 18;
        int closeX = wx + winW - 10 - closeW;
        int closeY = wy + 8;
        boolean closeHover = UiDraw.isHovered(mx, my, closeX, closeY, closeW, closeH);
        UiDraw.fillRounded(g, closeX, closeY, closeW, closeH, 4,
                ColorUtil.withAlpha(closeHover ? 0xEF4444 : theme.bgCard, (closeHover ? 0.85f : 0.8f) * open));
        g.centeredText(font, "x", closeX + closeW / 2, closeY + 5, ColorUtil.withAlpha(closeHover ? 0xFFFFFF : theme.textMuted, open));
        hitRects.add(new HitRect(closeX, closeY, closeW, closeH, this::onClose, null));

        boolean showSaved = System.currentTimeMillis() < savedBannerUntilMs;
        String saveLabel = showSaved ? "Saved" : "Save";
        int saveW = font.width(saveLabel) + 14;
        int saveX = closeX - 6 - saveW;
        int saveY = wy + 8;
        boolean saveHover = UiDraw.isHovered(mx, my, saveX, saveY, saveW, closeH);
        int saveBg = showSaved ? 0x10B981 : (saveHover ? accent : theme.bgCard);
        UiDraw.fillRounded(g, saveX, saveY, saveW, closeH, 4, ColorUtil.withAlpha(saveBg, (saveHover || showSaved ? 0.85f : 0.8f) * open));
        UiDraw.outlineRounded(g, saveX, saveY, saveW, closeH, 4, ColorUtil.withAlpha(theme.border, 0.6f * open));
        g.centeredText(font, saveLabel, saveX + saveW / 2, saveY + 5, ColorUtil.withAlpha(saveHover || showSaved ? 0xFFFFFF : theme.textPrimary, open));
        hitRects.add(new HitRect(saveX, saveY, saveW, closeH, () -> {
            LuminaClient.getInstance().getConfigManager().save();
            savedBannerUntilMs = System.currentTimeMillis() + 1400L;
        }, null));

        // Clear Cache button next to Save
        String clearLabel = "Clear Cache";
        int clearW = font.width(clearLabel) + 12;
        int clearX = saveX - 6 - clearW;
        int clearY = wy + 8;
        boolean clearHover = UiDraw.isHovered(mx, my, clearX, clearY, clearW, closeH);
        UiDraw.fillRounded(g, clearX, clearY, clearW, closeH, 4, ColorUtil.withAlpha(clearHover ? 0xF59E0B : theme.bgCard, (clearHover ? 0.85f : 0.8f) * open));
        UiDraw.outlineRounded(g, clearX, clearY, clearW, closeH, 4, ColorUtil.withAlpha(theme.border, 0.6f * open));
        g.centeredText(font, clearLabel, clearX + clearW / 2, clearY + 5, ColorUtil.withAlpha(clearHover ? 0xFFFFFF : theme.textMuted, open));
        hitRects.add(new HitRect(clearX, clearY, clearW, closeH, () -> {
            LuminaClient.getInstance().getDiscoveryCache().clear();
            LuminaClient.getInstance().getSoundTracker().clear();
            LuminaClient.getInstance().getBaseDetector().clear();
            LuminaClient.getInstance().getDebrisScanner().clear();
        }, null));
    }

    private void renderSidebar(GuiGraphicsExtractor g, int x, int y, int w, int h, ClickGuiModule.ThemePreset theme, int accent, float open, int mx, int my) {
        int pad = 10;
        // Search box
        searchBoxX = x + pad;
        searchBoxY = y + pad;
        searchBoxW = w - pad * 2;
        searchBoxH = 20;

        boolean searchHover = UiDraw.isHovered(mx, my, searchBoxX, searchBoxY, searchBoxW, searchBoxH);
        UiDraw.fillRounded(g, searchBoxX, searchBoxY, searchBoxW, searchBoxH, 5, ColorUtil.withAlpha(theme.bgBase, 0.9f * open));
        int searchBorder = searchFocused ? accent : (searchHover ? ColorUtil.brighten(theme.border, 0.25f) : theme.border);
        UiDraw.outlineRounded(g, searchBoxX, searchBoxY, searchBoxW, searchBoxH, 5, ColorUtil.withAlpha(searchBorder, 0.85f * open));

        String searchDisplay = searchQuery.isEmpty() ? (searchFocused ? "|" : "Search...") : (searchQuery + (searchFocused && (System.currentTimeMillis() / 500) % 2 == 0 ? "|" : ""));
        int searchTextColor = searchQuery.isEmpty() ? theme.textMuted : theme.textPrimary;
        UiDraw.drawClippedText(g, font, searchDisplay, searchBoxX + 7, searchBoxY + 6, searchBoxW - 14, ColorUtil.withAlpha(searchTextColor, open));

        // Section label
        int curY = searchBoxY + searchBoxH + 14;
        g.text(font, "NAVIGATION", x + pad + 2, curY, ColorUtil.withAlpha(theme.textMuted, 0.72f * open), false);
        curY += 14;

        // "All Modules" tab
        int totalModules = LuminaClient.getInstance().getModuleManager().getModules().size();
        curY = renderCategoryTab(g, x + pad, curY, w - pad * 2, "All Modules", totalModules, activeCategory == null, theme, accent, open, mx, my, () -> {
            activeCategory = null;
            moduleScroll = 0;
        });

        for (Category cat : Category.values()) {
            int count = LuminaClient.getInstance().getModuleManager().getByCategory(cat).size();
            curY = renderCategoryTab(g, x + pad, curY, w - pad * 2, cat.getDisplayName(), count, activeCategory == cat, theme, accent, open, mx, my, () -> {
                activeCategory = cat;
                moduleScroll = 0;
            });
        }

        // Bottom info card
        int cardH = 44;
        int cardY = y + h - pad - cardH;
        if (cardY > curY + 8) {
            UiDraw.fillRounded(g, x + pad, cardY, w - pad * 2, cardH, 6, ColorUtil.withAlpha(theme.bgCard, 0.65f * open));
            UiDraw.outlineRounded(g, x + pad, cardY, w - pad * 2, cardH, 6, ColorUtil.withAlpha(theme.border, 0.5f * open));
            g.text(font, "Quick Tips", x + pad + 7, cardY + 7, ColorUtil.withAlpha(theme.textPrimary, 0.9f * open), false);
            g.text(font, "RClick: Toggle", x + pad + 7, cardY + 19, ColorUtil.withAlpha(theme.textMuted, 0.85f * open), false);
            g.text(font, "Drag top bar", x + pad + 7, cardY + 30, ColorUtil.withAlpha(theme.textMuted, 0.85f * open), false);
        }
    }

    private int renderCategoryTab(GuiGraphicsExtractor g, int x, int y, int w, String label, int count, boolean active,
                                  ClickGuiModule.ThemePreset theme, int accent, float open, int mx, int my, Runnable onClick) {
        int tabH = 24;
        boolean hovered = UiDraw.isHovered(mx, my, x, y, w, tabH);

        if (active) {
            UiDraw.fillRounded(g, x, y, w, tabH, 5, ColorUtil.withAlpha(accent, 0.20f * open));
            UiDraw.outlineRounded(g, x, y, w, tabH, 5, ColorUtil.withAlpha(accent, 0.45f * open));
            UiDraw.fillRounded(g, x + 2, y + 5, 2, tabH - 10, 1, ColorUtil.withAlpha(accent, open));
        } else if (hovered) {
            UiDraw.fillRounded(g, x, y, w, tabH, 5, ColorUtil.withAlpha(theme.bgCard, 0.72f * open));
        }

        int textColor = active ? theme.textPrimary : (hovered ? theme.textPrimary : theme.textMuted);
        g.text(font, label, x + 9, y + 8, ColorUtil.withAlpha(textColor, open), false);

        String countStr = String.valueOf(count);
        int cw = font.width(countStr);
        g.text(font, countStr, x + w - cw - 7, y + 8, ColorUtil.withAlpha(active ? ColorUtil.brighten(accent, 0.3f) : theme.textMuted, 0.85f * open), false);

        hitRects.add(new HitRect(x, y, w, tabH, onClick, null));
        return y + tabH + 4;
    }

    private List<Module> getFilteredModules() {
        List<Module> base = LuminaClient.getInstance().getModuleManager().getByCategory(activeCategory);
        if (searchQuery.isBlank()) return base;

        String q = searchQuery.toLowerCase(Locale.ROOT).trim();
        List<Module> result = new ArrayList<>();
        for (Module m : base) {
            boolean matches = m.getName().toLowerCase(Locale.ROOT).contains(q)
                    || m.getDescription().toLowerCase(Locale.ROOT).contains(q);
            if (!matches) {
                for (Setting<?> s : m.getSettings()) {
                    if (s.getName().toLowerCase(Locale.ROOT).contains(q) || s.getGroup().toLowerCase(Locale.ROOT).contains(q)) {
                        matches = true;
                        break;
                    }
                }
            }
            if (matches) result.add(m);
        }
        return result;
    }

    private void renderModuleColumn(GuiGraphicsExtractor g, int x, int y, int w, int h, ClickGuiModule.ThemePreset theme,
                                    int accent, float open, float dtSec, int mx, int my) {
        int pad = 10;
        String header = activeCategory == null ? "ALL MODULES" : activeCategory.getDisplayName().toUpperCase(Locale.ROOT);
        g.text(font, header, x + pad, y + 10, ColorUtil.withAlpha(theme.textMuted, 0.78f * open), false);

        int listTop = y + 24;
        int listH = h - 28;
        List<Module> modules = getFilteredModules();

        int cardH = 54;
        int gap = 7;
        int totalContentH = modules.size() * (cardH + gap) + 4;
        maxModuleScroll = Math.max(0, totalContentH - listH);
        moduleScroll = Math.clamp(moduleScroll, 0, maxModuleScroll);

        g.enableScissor(x, listTop, x + w, listTop + listH);
        int curY = listTop + 2 - (int) Math.round(moduleScroll);

        if (modules.isEmpty()) {
            g.centeredText(font, "No matches", x + w / 2, listTop + 28, ColorUtil.withAlpha(theme.textMuted, open));
        }

        for (Module mod : modules) {
            int cardX = x + pad;
            int cardW = w - pad * 2;
            boolean inView = curY + cardH >= listTop && curY <= listTop + listH;
            if (inView) {
                boolean selected = (mod == selectedModule);
                boolean hovered = UiDraw.isHovered(mx, my, cardX, curY, cardW, cardH)
                        && UiDraw.isHovered(mx, my, x, listTop, w, listH);

                int cardBg = selected
                        ? ColorUtil.lerpRgb(theme.bgCard, accent, 0.14f)
                        : (hovered ? ColorUtil.brighten(theme.bgCard, 0.05f) : theme.bgCard);
                int cardBorder = selected ? accent : (hovered ? ColorUtil.brighten(theme.border, 0.2f) : theme.border);

                UiDraw.fillRounded(g, cardX, curY, cardW, cardH, 6, ColorUtil.withAlpha(cardBg, 0.90f * open));
                UiDraw.outlineRounded(g, cardX, curY, cardW, cardH, 6, ColorUtil.withAlpha(cardBorder, (selected ? 0.78f : 0.65f) * open));

                // Left status stripe
                if (mod.isEnabled() || selected) {
                    int stripeColor = mod.isEnabled() ? accent : ColorUtil.withAlpha(theme.textMuted, 0.45f);
                    UiDraw.fillRounded(g, cardX + 2, curY + 8, 2, cardH - 16, 1, ColorUtil.withAlpha(stripeColor, open));
                }

                // Title
                UiDraw.drawClippedText(g, font, mod.getName(), cardX + 10, curY + 9, cardW - 50, ColorUtil.withAlpha(theme.textPrimary, open));

                // Toggle switch on top-right
                int toggleW = 28;
                int toggleH = 14;
                int toggleX = cardX + cardW - toggleW - 8;
                int toggleY = curY + 8;
                if (mod.isToggleable()) {
                    float anim = stepToggleAnim("mod:" + mod.getId(), mod.isEnabled(), dtSec);
                    UiDraw.drawToggleSwitch(g, toggleX, toggleY, toggleW, toggleH, anim, accent, ColorUtil.withAlpha(theme.bgBase, 0.95f * open));
                    hitRects.add(new HitRect(toggleX - 2, toggleY - 2, toggleW + 4, toggleH + 4, mod::toggle, null));
                } else {
                    String hubTag = "UI";
                    int tagW = font.width(hubTag) + 8;
                    UiDraw.fillRounded(g, cardX + cardW - tagW - 8, toggleY, tagW, 13, 3, ColorUtil.withAlpha(accent, 0.2f * open));
                    g.text(font, hubTag, cardX + cardW - tagW - 4, toggleY + 3, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.35f), open), false);
                }

                // Subtitle / live HUD info
                String sub = (mod.isEnabled() && !mod.getHudInfo().isEmpty())
                        ? mod.getHudInfo()
                        : mod.getCategory().getDisplayName();
                UiDraw.drawClippedText(g, font, sub, cardX + 10, curY + 23, cardW - 20, ColorUtil.withAlpha(theme.textMuted, 0.9f * open));

                // Keybind chip at bottom-left
                if (mod.isToggleable()) {
                    boolean listening = (listeningBindModule == mod);
                    String bindLabel = listening ? "Press key..." : ("Key: " + formatKeyName(mod.getKeyCode()));
                    int bindW = Math.min(cardW - 20, font.width(bindLabel) + 10);
                    int bindX = cardX + 10;
                    int bindY = curY + 36;
                    int bindH = 13;
                    boolean bindHover = UiDraw.isHovered(mx, my, bindX, bindY, bindW, bindH);
                    int bindBg = listening ? accent : (bindHover ? ColorUtil.brighten(theme.bgBase, 0.08f) : theme.bgBase);
                    UiDraw.fillRounded(g, bindX, bindY, bindW, bindH, 3, ColorUtil.withAlpha(bindBg, 0.85f * open));
                    UiDraw.outlineRounded(g, bindX, bindY, bindW, bindH, 3, ColorUtil.withAlpha(listening ? accent : theme.border, 0.7f * open));
                    UiDraw.drawClippedText(g, font, bindLabel, bindX + 5, bindY + 3, bindW - 8,
                            ColorUtil.withAlpha(listening ? 0xFFFFFF : theme.textMuted, open));
                    hitRects.add(new HitRect(bindX, bindY, bindW, bindH, () -> {
                        listeningBindModule = (listeningBindModule == mod) ? null : mod;
                        searchFocused = false;
                    }, () -> {
                        mod.setKeyCode(-1);
                        listeningBindModule = null;
                    }));
                }

                // Whole card select (added AFTER toggle & bind so specific widgets win on click)
                hitRects.add(new HitRect(cardX, curY, cardW, cardH, () -> {
                    if (selectedModule != mod) {
                        selectedModule = mod;
                        settingsScroll = 0;
                    }
                }, mod::toggle));
            }
            curY += cardH + gap;
        }
        g.disableScissor();
    }

    private void renderSettingsInspector(GuiGraphicsExtractor g, int x, int y, int w, int h, ClickGuiModule.ThemePreset theme,
                                         int accent, float open, float dtSec, int mx, int my) {
        if (selectedModule == null) {
            g.centeredText(font, "Select a module", x + w / 2, y + h / 2, ColorUtil.withAlpha(theme.textMuted, open));
            return;
        }

        int pad = 12;
        int headerH = 48;

        // Inspector Header
        g.text(font, selectedModule.getName(), x + pad, y + 10, ColorUtil.withAlpha(theme.textPrimary, open), false);

        // Reset button on top-right
        String resetLabel = "Reset";
        int resetW = font.width(resetLabel) + 12;
        int resetX = x + w - pad - resetW;
        int resetY = y + 8;
        boolean resetHover = UiDraw.isHovered(mx, my, resetX, resetY, resetW, 15);
        UiDraw.fillRounded(g, resetX, resetY, resetW, 15, 4, ColorUtil.withAlpha(resetHover ? 0xEF4444 : theme.bgCard, (resetHover ? 0.75f : 0.85f) * open));
        UiDraw.outlineRounded(g, resetX, resetY, resetW, 15, 4, ColorUtil.withAlpha(theme.border, 0.7f * open));
        g.centeredText(font, resetLabel, resetX + resetW / 2, resetY + 4, ColorUtil.withAlpha(resetHover ? 0xFFFFFF : theme.textMuted, open));
        hitRects.add(new HitRect(resetX, resetY, resetW, 15, () -> selectedModule.resetSettings(), null));

        // Status pill next to Reset
        if (selectedModule.isToggleable()) {
            String stateLabel = selectedModule.isEnabled() ? "ON" : "OFF";
            int pillW = 28;
            int pillX = resetX - 6 - pillW;
            int pillColor = selectedModule.isEnabled() ? accent : theme.bgCard;
            UiDraw.fillRounded(g, pillX, resetY, pillW, 15, 4, ColorUtil.withAlpha(pillColor, (selectedModule.isEnabled() ? 0.9f : 0.85f) * open));
            g.centeredText(font, stateLabel, pillX + pillW / 2, resetY + 4,
                    ColorUtil.withAlpha(selectedModule.isEnabled() ? 0xFFFFFF : theme.textMuted, open));
            hitRects.add(new HitRect(pillX, resetY, pillW, 15, selectedModule::toggle, null));
        }

        // Description line
        UiDraw.drawClippedText(g, font, selectedModule.getDescription(), x + pad, y + 26, w - pad * 2, ColorUtil.withAlpha(theme.textMuted, 0.9f * open));
        g.fill(x + pad, y + headerH - 2, x + w - pad, y + headerH - 1, ColorUtil.withAlpha(theme.border, 0.6f * open));

        // Scrollable Settings Body
        int bodyTop = y + headerH;
        int bodyH = h - headerH - 6;
        int innerW = w - pad * 2 - 6; // leave room for sleek scrollbar

        boolean showHints = LuminaClient.getInstance().getClickGuiModule().showDescriptions.get();
        List<Setting<?>> visibleSettings = new ArrayList<>();
        for (Setting<?> s : selectedModule.getSettings()) {
            if (s.isVisible()) visibleSettings.add(s);
        }

        g.enableScissor(x, bodyTop, x + w, bodyTop + bodyH);

        int startY = bodyTop + 6 - (int) Math.round(settingsScroll);
        int curY = startY;
        String lastGroup = null;
        boolean inBody = UiDraw.isHovered(mx, my, x, bodyTop, w, bodyH);

        for (Setting<?> setting : visibleSettings) {
            // Section group header
            if (!setting.getGroup().equals(lastGroup)) {
                if (lastGroup != null) curY += 6;
                lastGroup = setting.getGroup();
                String groupTitle = lastGroup.toUpperCase(Locale.ROOT);
                g.text(font, groupTitle, x + pad, curY, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.25f), 0.9f * open), false);
                int gw = font.width(groupTitle);
                g.fill(x + pad + gw + 6, curY + 4, x + pad + innerW, curY + 5, ColorUtil.withAlpha(theme.border, 0.45f * open));
                curY += 14;
            }

            if (setting instanceof BooleanSetting boolSet) {
                curY = renderBooleanSetting(g, boolSet, x + pad, curY, innerW, showHints, theme, accent, open, dtSec, mx, my, inBody);
            } else if (setting instanceof ModeSetting<?> modeSet) {
                curY = renderModeSetting(g, modeSet, x + pad, curY, innerW, showHints, theme, accent, open, mx, my, inBody);
            } else if (setting instanceof NumberSetting numSet) {
                curY = renderNumberSetting(g, numSet, x + pad, curY, innerW, showHints, theme, accent, open, mx, my, inBody);
            } else if (setting instanceof ColorSetting colorSet) {
                curY = renderColorSetting(g, colorSet, x + pad, curY, innerW, showHints, theme, accent, open, mx, my, inBody);
            }
            curY += 5;
        }

        int totalHeight = (curY - startY) + 12;
        maxSettingsScroll = Math.max(0, totalHeight - bodyH);
        settingsScroll = Math.clamp(settingsScroll, 0, maxSettingsScroll);

        g.disableScissor();

        // Sleek scrollbar indicator
        if (maxSettingsScroll > 0) {
            int barX = x + w - 6;
            int barTrackY = bodyTop + 4;
            int barTrackH = bodyH - 8;
            UiDraw.fillRounded(g, barX, barTrackY, 3, barTrackH, 1, ColorUtil.withAlpha(theme.bgCard, 0.65f * open));
            int thumbH = Math.max(22, (int) Math.round(barTrackH * (bodyH / (double) totalHeight)));
            int thumbY = barTrackY + (int) Math.round((barTrackH - thumbH) * (settingsScroll / maxSettingsScroll));
            UiDraw.fillRounded(g, barX, thumbY, 3, thumbH, 1, ColorUtil.withAlpha(accent, 0.78f * open));
        }
    }

    private int renderBooleanSetting(GuiGraphicsExtractor g, BooleanSetting setting, int x, int y, int w, boolean showHints,
                                     ClickGuiModule.ThemePreset theme, int accent, float open, float dtSec, int mx, int my, boolean inBody) {
        int rowH = showHints ? 30 : 22;
        boolean hovered = inBody && UiDraw.isHovered(mx, my, x, y, w, rowH);

        UiDraw.fillRounded(g, x, y, w, rowH, 5, ColorUtil.withAlpha(hovered ? ColorUtil.brighten(theme.bgCard, 0.04f) : theme.bgCard, 0.72f * open));
        UiDraw.outlineRounded(g, x, y, w, rowH, 5, ColorUtil.withAlpha(theme.border, 0.45f * open));

        UiDraw.drawClippedText(g, font, setting.getName(), x + 8, y + (showHints ? 6 : 7), w - 48, ColorUtil.withAlpha(theme.textPrimary, open));
        if (showHints) {
            UiDraw.drawClippedText(g, font, setting.getDescription(), x + 8, y + 17, w - 48, ColorUtil.withAlpha(theme.textMuted, 0.82f * open));
        }

        int toggleW = 28;
        int toggleH = 14;
        int toggleX = x + w - toggleW - 8;
        int toggleY = y + (rowH - toggleH) / 2;
        float anim = stepToggleAnim(selectedModule.getId() + ":" + setting.getId(), setting.get(), dtSec);
        UiDraw.drawToggleSwitch(g, toggleX, toggleY, toggleW, toggleH, anim, accent, ColorUtil.withAlpha(theme.bgBase, 0.95f * open));

        if (inBody) {
            hitRects.add(new HitRect(x, y, w, rowH, setting::toggle, setting::toggle));
        }
        return y + rowH;
    }

    private int renderModeSetting(GuiGraphicsExtractor g, ModeSetting<?> setting, int x, int y, int w, boolean showHints,
                                  ClickGuiModule.ThemePreset theme, int accent, float open, int mx, int my, boolean inBody) {
        int rowH = showHints ? 34 : 26;
        boolean hovered = inBody && UiDraw.isHovered(mx, my, x, y, w, rowH);

        UiDraw.fillRounded(g, x, y, w, rowH, 5, ColorUtil.withAlpha(hovered ? ColorUtil.brighten(theme.bgCard, 0.04f) : theme.bgCard, 0.72f * open));
        UiDraw.outlineRounded(g, x, y, w, rowH, 5, ColorUtil.withAlpha(theme.border, 0.45f * open));

        String modeText = setting.getDisplayName();
        int chipW = Math.max(66, font.width(modeText) + 26);
        int chipH = 16;
        int chipX = x + w - chipW - 8;
        int chipY = y + (rowH - chipH) / 2;

        UiDraw.drawClippedText(g, font, setting.getName(), x + 8, y + (showHints ? 7 : 9), chipX - x - 12, ColorUtil.withAlpha(theme.textPrimary, open));
        if (showHints) {
            UiDraw.drawClippedText(g, font, setting.getDescription(), x + 8, y + 19, chipX - x - 12, ColorUtil.withAlpha(theme.textMuted, 0.82f * open));
        }

        // Mode pill with prev/next arrows
        boolean chipHover = inBody && UiDraw.isHovered(mx, my, chipX, chipY, chipW, chipH);
        UiDraw.fillRounded(g, chipX, chipY, chipW, chipH, 4, ColorUtil.withAlpha(chipHover ? accent : theme.bgBase, (chipHover ? 0.28f : 0.9f) * open));
        UiDraw.outlineRounded(g, chipX, chipY, chipW, chipH, 4, ColorUtil.withAlpha(chipHover ? accent : theme.border, 0.78f * open));

        g.text(font, "<", chipX + 4, chipY + 4, ColorUtil.withAlpha(theme.textMuted, open), false);
        g.centeredText(font, modeText, chipX + chipW / 2, chipY + 4, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.35f), open));
        g.text(font, ">", chipX + chipW - 9, chipY + 4, ColorUtil.withAlpha(theme.textMuted, open), false);

        if (inBody) {
            hitRects.add(new HitRect(chipX, chipY, 14, chipH, setting::previous, setting::next));
            hitRects.add(new HitRect(chipX + chipW - 14, chipY, 14, chipH, setting::next, setting::previous));
            hitRects.add(new HitRect(x, y, w, rowH, setting::next, setting::previous));
        }
        return y + rowH;
    }

    private int renderNumberSetting(GuiGraphicsExtractor g, NumberSetting setting, int x, int y, int w, boolean showHints,
                                    ClickGuiModule.ThemePreset theme, int accent, float open, int mx, int my, boolean inBody) {
        int rowH = showHints ? 42 : 34;
        boolean hovered = inBody && UiDraw.isHovered(mx, my, x, y, w, rowH);

        UiDraw.fillRounded(g, x, y, w, rowH, 5, ColorUtil.withAlpha(hovered ? ColorUtil.brighten(theme.bgCard, 0.04f) : theme.bgCard, 0.72f * open));
        UiDraw.outlineRounded(g, x, y, w, rowH, 5, ColorUtil.withAlpha(theme.border, 0.45f * open));

        String valStr = setting.formatValue();
        int valW = font.width(valStr) + 10;
        int valX = x + w - valW - 8;
        int valY = y + 5;

        UiDraw.drawClippedText(g, font, setting.getName(), x + 8, y + 6, valX - x - 12, ColorUtil.withAlpha(theme.textPrimary, open));

        UiDraw.fillRounded(g, valX, valY, valW, 12, 3, ColorUtil.withAlpha(accent, 0.20f * open));
        g.centeredText(font, valStr, valX + valW / 2, valY + 2, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.35f), open));

        int trackX = x + 10;
        int trackW = w - 20;
        int trackY = showHints ? y + 22 : y + 22;
        int trackH = 4;

        UiDraw.fillRounded(g, trackX, trackY, trackW, trackH, 2, ColorUtil.withAlpha(theme.bgBase, 0.95f * open));
        double norm = setting.getNormalized();
        int fillW = Math.max(4, (int) Math.round(trackW * norm));
        UiDraw.fillRounded(g, trackX, trackY, fillW, trackH, 2, ColorUtil.withAlpha(accent, open));

        int thumbX = trackX + (int) Math.round(trackW * norm) - 4;
        int thumbY = trackY - 2;
        UiDraw.fillRounded(g, thumbX, thumbY, 8, 8, 4, ColorUtil.withAlpha(0xFFFFFF, open));
        UiDraw.outlineRounded(g, thumbX, thumbY, 8, 8, 4, ColorUtil.withAlpha(accent, open));

        if (showHints) {
            UiDraw.drawClippedText(g, font, setting.getDescription(), x + 8, y + 31, w - 16, ColorUtil.withAlpha(theme.textMuted, 0.78f * open));
        }

        if (inBody) {
            sliderZones.add(new SliderZone(setting, trackX - 4, trackY - 6, trackW + 8, trackH + 12));
        }
        return y + rowH;
    }

    private int renderColorSetting(GuiGraphicsExtractor g, ColorSetting setting, int x, int y, int w, boolean showHints,
                                   ClickGuiModule.ThemePreset theme, int accent, float open, int mx, int my, boolean inBody) {
        String key = selectedModule.getId() + ":" + setting.getId();
        boolean expanded = expandedColorPickers.contains(key);
        int headerH = showHints ? 30 : 24;
        int pickerH = expanded ? 102 : 0;
        int totalH = headerH + pickerH;

        boolean headerHover = inBody && UiDraw.isHovered(mx, my, x, y, w, headerH);

        UiDraw.fillRounded(g, x, y, w, totalH, 5, ColorUtil.withAlpha(headerHover ? ColorUtil.brighten(theme.bgCard, 0.04f) : theme.bgCard, 0.78f * open));
        UiDraw.outlineRounded(g, x, y, w, totalH, 5, ColorUtil.withAlpha(expanded ? accent : theme.border, (expanded ? 0.65f : 0.45f) * open));

        // Swatch preview + Hex badge on right
        int swatchW = 22;
        int swatchH = 14;
        int swatchX = x + w - swatchW - 8;
        int swatchY = y + (headerH - swatchH) / 2;

        String hex = setting.toHex();
        int hexW = font.width(hex) + 8;
        int hexX = swatchX - hexW - 5;

        UiDraw.drawClippedText(g, font, setting.getName(), x + 8, y + (showHints ? 6 : 8), hexX - x - 12, ColorUtil.withAlpha(theme.textPrimary, open));
        if (showHints) {
            UiDraw.drawClippedText(g, font, setting.getDescription(), x + 8, y + 17, hexX - x - 12, ColorUtil.withAlpha(theme.textMuted, 0.80f * open));
        }

        UiDraw.fillRounded(g, hexX, swatchY, hexW, swatchH, 3, ColorUtil.withAlpha(theme.bgBase, 0.9f * open));
        g.centeredText(font, hex, hexX + hexW / 2, swatchY + 3, ColorUtil.withAlpha(theme.textMuted, open));

        UiDraw.fillRounded(g, swatchX, swatchY, swatchW, swatchH, 4, ColorUtil.withAlpha(setting.getRgb(), open));
        UiDraw.outlineRounded(g, swatchX, swatchY, swatchW, swatchH, 4, ColorUtil.withAlpha(0xFFFFFF, 0.35f * open));

        if (inBody) {
            hitRects.add(new HitRect(x, y, w, headerH, () -> {
                if (expandedColorPickers.contains(key)) {
                    expandedColorPickers.remove(key);
                } else {
                    expandedColorPickers.add(key);
                }
            }, null));
        }

        if (expanded) {
            int px = x + 8;
            int py = y + headerH + 4;
            int pw = w - 16;

            float[] hsb = setting.getHsb();
            float hue = (hsb[1] > 0.01f && hsb[2] > 0.01f) ? hsb[0] : colorHueMemory.getOrDefault(key, hsb[0]);
            colorHueMemory.put(key, hue);

            // 1. 2D Saturation x Brightness gradient square
            int svW = pw;
            int svH = 54;
            int cols = 22;
            int rows = 14;
            for (int r = 0; r < rows; r++) {
                float bright = 1.0f - (r / (float) (rows - 1));
                int y0 = py + (r * svH) / rows;
                int y1 = py + ((r + 1) * svH) / rows;
                for (int c = 0; c < cols; c++) {
                    float sat = c / (float) (cols - 1);
                    int x0 = px + (c * svW) / cols;
                    int x1 = px + ((c + 1) * svW) / cols;
                    int rgb = Color.HSBtoRGB(hue, sat, bright) & 0x00FFFFFF;
                    g.fill(x0, y0, x1, y1, ColorUtil.withAlpha(rgb, open));
                }
            }
            g.outline(px, py, svW, svH, ColorUtil.withAlpha(theme.border, 0.85f * open));

            // Crosshair indicator
            int cx = px + Math.clamp(Math.round(hsb[1] * (svW - 1)), 2, svW - 3);
            int cy = py + Math.clamp(Math.round((1.0f - hsb[2]) * (svH - 1)), 2, svH - 3);
            g.fill(cx - 3, cy - 3, cx + 4, cy + 4, ColorUtil.withAlpha(0x000000, 0.85f * open));
            g.fill(cx - 2, cy - 2, cx + 3, cy + 3, ColorUtil.withAlpha(0xFFFFFF, open));
            g.fill(cx - 1, cy - 1, cx + 2, cy + 2, ColorUtil.withAlpha(setting.getRgb(), open));

            if (inBody) {
                svZones.add(new SvZone(setting, px, py, svW, svH));
            }

            // 2. Hue spectrum bar
            int hy = py + svH + 6;
            int hh = 10;
            int hueSteps = 36;
            for (int i = 0; i < hueSteps; i++) {
                float hVal = i / (float) hueSteps;
                int x0 = px + (i * pw) / hueSteps;
                int x1 = px + ((i + 1) * pw) / hueSteps;
                int rgb = Color.HSBtoRGB(hVal, 1.0f, 1.0f) & 0x00FFFFFF;
                g.fill(x0, hy, x1, hy + hh, ColorUtil.withAlpha(rgb, open));
            }
            g.outline(px, hy, pw, hh, ColorUtil.withAlpha(theme.border, 0.85f * open));

            int hx = px + Math.clamp(Math.round(hue * (pw - 2)), 1, pw - 2);
            g.fill(hx - 2, hy - 1, hx + 2, hy + hh + 1, ColorUtil.withAlpha(0xFFFFFF, open));
            g.outline(hx - 2, hy - 1, 4, hh + 2, ColorUtil.withAlpha(0x000000, 0.8f * open));

            if (inBody) {
                hueZones.add(new HueZone(setting, px, hy - 2, pw, hh + 4));
            }

            // 3. Curated quick-preset swatches
            int sy = hy + hh + 7;
            int swatchCount = COLOR_PRESETS.length;
            int swatchGap = 4;
            int itemW = (pw - swatchGap * (swatchCount - 1)) / swatchCount;
            for (int i = 0; i < swatchCount; i++) {
                int presetRgb = COLOR_PRESETS[i];
                int sx = px + i * (itemW + swatchGap);
                boolean activePreset = setting.getRgb() == presetRgb;
                UiDraw.fillRounded(g, sx, sy, itemW, 13, 3, ColorUtil.withAlpha(presetRgb, open));
                if (activePreset) {
                    UiDraw.outlineRounded(g, sx, sy, itemW, 13, 3, ColorUtil.withAlpha(0xFFFFFF, open));
                }
                if (inBody) {
                    hitRects.add(new HitRect(sx, sy, itemW, 13, () -> {
                        setting.set(presetRgb);
                        float[] nhsb = setting.getHsb();
                        colorHueMemory.put(key, nhsb[0]);
                    }, null));
                }
            }
        }

        return y + totalH;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double mx = event.x();
        double my = event.y();

        // Check search box focus
        if (UiDraw.isHovered(mx, my, searchBoxX, searchBoxY, searchBoxW, searchBoxH)) {
            searchFocused = true;
            listeningBindModule = null;
            if (event.isRightMouse()) {
                searchQuery = "";
            }
            return true;
        } else {
            searchFocused = false;
        }

        // Check sliders first (left click starts drag)
        if (event.isLeftMouse()) {
            for (SliderZone zone : sliderZones) {
                if (zone.contains(mx, my)) {
                    draggingSlider = zone.setting();
                    draggingSliderX = zone.x() + 4;
                    draggingSliderW = Math.max(1, zone.w() - 8);
                    updateSliderFromMouse(mx);
                    return true;
                }
            }
            for (SvZone zone : svZones) {
                if (zone.contains(mx, my)) {
                    draggingSvColor = zone.setting();
                    svBoxX = zone.x();
                    svBoxY = zone.y();
                    svBoxW = Math.max(1, zone.w());
                    svBoxH = Math.max(1, zone.h());
                    String key = selectedModule.getId() + ":" + zone.setting().getId();
                    draggingHue = colorHueMemory.getOrDefault(key, zone.setting().getHsb()[0]);
                    updateSvFromMouse(mx, my);
                    return true;
                }
            }
            for (HueZone zone : hueZones) {
                if (zone.contains(mx, my)) {
                    draggingHueColor = zone.setting();
                    hueBarX = zone.x();
                    hueBarW = Math.max(1, zone.w());
                    updateHueFromMouse(mx);
                    return true;
                }
            }
        }

        // Check interactive hit rects (in order: more specific buttons registered before parent cards)
        for (HitRect rect : hitRects) {
            if (rect.contains(mx, my)) {
                if (event.isLeftMouse() && rect.onLeftClick() != null) {
                    rect.onLeftClick().run();
                    return true;
                }
                if (event.isRightMouse() && rect.onRightClick() != null) {
                    rect.onRightClick().run();
                    return true;
                }
            }
        }

        // Title bar drag
        if (event.isLeftMouse() && UiDraw.isHovered(mx, my, winX, winY, winW, TITLE_BAR_H)) {
            draggingWindow = true;
            dragOffsetX = (int) Math.round(mx) - winX;
            dragOffsetY = (int) Math.round(my) - winY;
            return true;
        }

        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        double mx = event.x();
        double my = event.y();

        if (draggingSlider != null) {
            updateSliderFromMouse(mx);
            return true;
        }
        if (draggingSvColor != null) {
            updateSvFromMouse(mx, my);
            return true;
        }
        if (draggingHueColor != null) {
            updateHueFromMouse(mx);
            return true;
        }
        if (draggingWindow) {
            winX = (int) Math.round(mx) - dragOffsetX;
            winY = (int) Math.round(my) - dragOffsetY;
            clampWindowPosition();
            LuminaClient.getInstance().getConfigManager().setGuiPosition(winX, winY);
            return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        draggingWindow = false;
        draggingSlider = null;
        draggingSvColor = null;
        draggingHueColor = null;
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double step = 22.0;
        if (UiDraw.isHovered(mouseX, mouseY, settingsX, settingsY, settingsW, settingsH)) {
            settingsScroll = Math.clamp(settingsScroll - scrollY * step, 0.0, maxSettingsScroll);
            return true;
        }
        if (UiDraw.isHovered(mouseX, mouseY, moduleListX, moduleListY, moduleListW, moduleListH)) {
            moduleScroll = Math.clamp(moduleScroll - scrollY * step, 0.0, maxModuleScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        int key = event.key();

        if (listeningBindModule != null) {
            if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_BACKSPACE || key == InputConstants.KEY_DELETE) {
                listeningBindModule.setKeyCode(-1);
            } else {
                listeningBindModule.setKeyCode(key);
            }
            listeningBindModule = null;
            return true;
        }

        if (searchFocused) {
            if (key == InputConstants.KEY_ESCAPE) {
                searchFocused = false;
                return true;
            }
            if (key == InputConstants.KEY_BACKSPACE && !searchQuery.isEmpty()) {
                searchQuery = searchQuery.substring(0, searchQuery.length() - 1);
                return true;
            }
        }

        if (key == InputConstants.KEY_ESCAPE || key == InputConstants.KEY_RSHIFT || LuminaClient.getInstance().matchesOpenGuiKey(event)) {
            LuminaClient.getInstance().markGuiClosedFromKey();
            onClose();
            return true;
        }

        return super.keyPressed(event);
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (listeningBindModule != null) {
            return true;
        }
        if (searchFocused && event.isAllowedChatCharacter()) {
            if (searchQuery.length() < 24) {
                searchQuery += event.codepointAsString();
            }
            return true;
        }
        return super.charTyped(event);
    }

    @Override
    public void removed() {
        super.removed();
        LuminaClient.getInstance().getConfigManager().setGuiPosition(winX, winY);
        LuminaClient.getInstance().getConfigManager().save();
    }

    private void updateSliderFromMouse(double mx) {
        double ratio = (mx - draggingSliderX) / (double) draggingSliderW;
        draggingSlider.setNormalized(ratio);
    }

    private void updateSvFromMouse(double mx, double my) {
        float sat = (float) Math.clamp((mx - svBoxX) / (double) svBoxW, 0.0, 1.0);
        float bright = (float) Math.clamp(1.0 - (my - svBoxY) / (double) svBoxH, 0.0, 1.0);
        draggingSvColor.setHsb(draggingHue, sat, bright);
    }

    private void updateHueFromMouse(double mx) {
        float hue = (float) Math.clamp((mx - hueBarX) / (double) hueBarW, 0.0, 0.9999);
        String key = selectedModule.getId() + ":" + draggingHueColor.getId();
        colorHueMemory.put(key, hue);
        float[] hsb = draggingHueColor.getHsb();
        float sat = hsb[1] < 0.05f ? 0.85f : hsb[1];
        float bright = hsb[2] < 0.05f ? 0.95f : hsb[2];
        draggingHueColor.setHsb(hue, sat, bright);
    }

    private static String formatKeyName(int keyCode) {
        if (keyCode < 0) return "None";
        try {
            String raw = InputConstants.Type.KEYBOARD.getOrCreate(keyCode).getDisplayName().getString();
            return raw.length() > 10 ? raw.substring(0, 10) : raw;
        } catch (Exception e) {
            return "K" + keyCode;
        }
    }
}
