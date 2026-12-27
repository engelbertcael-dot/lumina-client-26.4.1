package com.lumina.client.render;

import com.lumina.client.LuminaClient;
import com.lumina.client.gui.UiDraw;
import com.lumina.client.module.Module;
import com.lumina.client.module.impl.ClickGuiModule;
import com.lumina.client.module.impl.HudModule;
import com.lumina.client.util.ColorUtil;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class HudRenderer {
    private HudRenderer() {
    }

    public static void register() {
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(LuminaClient.MOD_ID, "hud_overlay"),
                HudRenderer::extractHud
        );
    }

    private static void extractHud(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        HudModule hud = LuminaClient.getInstance().getModuleManager().get(HudModule.class);
        if (hud == null || !hud.isEnabled()) return;

        ClickGuiModule guiMod = LuminaClient.getInstance().getClickGuiModule();
        ClickGuiModule.ThemePreset theme = guiMod.theme.get();
        int accent = guiMod.accentColor.getRgb();
        float bgAlpha = hud.backgroundOpacity.getFloat() / 100.0f;
        Font font = mc.font;

        // Top-left minimal watermark pill
        if (hud.showWatermark.get()) {
            String title = "LUMINA";
            String tag = "26.4.1";
            int padX = 7;
            int w = padX * 2 + font.width(title) + 6 + font.width(tag) + 4;
            int h = 18;
            int x = 8;
            int y = 8;

            if (bgAlpha > 0.02f) {
                UiDraw.fillRounded(g, x, y, w, h, 5, ColorUtil.withAlpha(theme.bgBase, bgAlpha));
                UiDraw.outlineRounded(g, x, y, w, h, 5, ColorUtil.withAlpha(theme.border, Math.min(0.85f, bgAlpha)));
            }
            UiDraw.fillRounded(g, x + 2, y + 4, 2, h - 8, 1, ColorUtil.withAlpha(accent, 1.0f));
            g.text(font, title, x + padX + 2, y + 5, ColorUtil.withAlpha(theme.textPrimary, 1.0f), false);
            g.text(font, tag, x + padX + 2 + font.width(title) + 5, y + 5, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.35f), 0.95f), false);
        }

        // Top-right active modules & live counts
        if (hud.showActiveModules.get()) {
            List<Module> active = new ArrayList<>();
            for (Module mod : LuminaClient.getInstance().getModuleManager().getModules()) {
                if (mod.isToggleable() && mod.isEnabled() && mod != hud) {
                    active.add(mod);
                }
            }
            active.sort(Comparator.comparingInt((Module m) -> {
                String line = formatModuleLine(m, hud.showLiveCounts.get());
                return font.width(line);
            }).reversed());

            int screenW = g.guiWidth();
            int y = 8;
            for (Module mod : active) {
                String name = mod.getName();
                String info = hud.showLiveCounts.get() ? mod.getHudInfo() : "";
                int nameW = font.width(name);
                int infoW = info.isEmpty() ? 0 : font.width(info) + 5;
                int pillW = nameW + infoW + 14;
                int pillH = 16;
                int x = screenW - 8 - pillW;

                if (bgAlpha > 0.02f) {
                    UiDraw.fillRounded(g, x, y, pillW, pillH, 4, ColorUtil.withAlpha(theme.bgBase, bgAlpha));
                    UiDraw.outlineRounded(g, x, y, pillW, pillH, 4, ColorUtil.withAlpha(theme.border, Math.min(0.75f, bgAlpha)));
                }
                UiDraw.fillRounded(g, x + pillW - 4, y + 3, 2, pillH - 6, 1, ColorUtil.withAlpha(accent, 1.0f));
                g.text(font, name, x + 6, y + 4, ColorUtil.withAlpha(theme.textPrimary, 1.0f), false);
                if (!info.isEmpty()) {
                    g.text(font, info, x + 6 + nameW + 5, y + 4, ColorUtil.withAlpha(theme.textMuted, 0.95f), false);
                }
                y += pillH + 3;
            }
        }
    }

    private static String formatModuleLine(Module mod, boolean showCounts) {
        if (!showCounts) return mod.getName();
        String info = mod.getHudInfo();
        return info.isEmpty() ? mod.getName() : mod.getName() + " " + info;
    }
}
