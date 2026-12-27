package com.lumina.client.gui;

import com.lumina.client.util.ColorUtil;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class UiDraw {
    private UiDraw() {
    }

    public static void fillRounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
        if (w <= 0 || h <= 0) return;
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        if (r <= 0) {
            g.fill(x, y, x + w, y + h, color);
            return;
        }
        // Center body
        g.fill(x, y + r, x + w, y + h - r, color);
        // Top & bottom strips using circle row insets for smooth corners
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = r - (int) Math.round(Math.sqrt(Math.max(0.0, r * r - dy * dy)));
            g.fill(x + inset, y + i, x + w - inset, y + i + 1, color);
            g.fill(x + inset, y + h - 1 - i, x + w - inset, y + h - i, color);
        }
    }

    public static void outlineRounded(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int color) {
        if (w <= 1 || h <= 1) return;
        int r = Math.min(radius, Math.min(w / 2, h / 2));
        if (r <= 0) {
            g.outline(x, y, w, h, color);
            return;
        }
        // Straight edges
        g.fill(x + r, y, x + w - r, y + 1, color);
        g.fill(x + r, y + h - 1, x + w - r, y + h, color);
        g.fill(x, y + r, x + 1, y + h - r, color);
        g.fill(x + w - 1, y + r, x + w, y + h - r, color);

        // Corner pixels
        int prevInset = r;
        for (int i = 0; i < r; i++) {
            double dy = r - i - 0.5;
            int inset = r - (int) Math.round(Math.sqrt(Math.max(0.0, r * r - dy * dy)));
            int span = Math.max(1, prevInset - inset);
            // Top-left & top-right
            g.fill(x + inset, y + i, x + inset + span, y + i + 1, color);
            g.fill(x + w - inset - span, y + i, x + w - inset, y + i + 1, color);
            // Bottom-left & bottom-right
            g.fill(x + inset, y + h - 1 - i, x + inset + span, y + h - i, color);
            g.fill(x + w - inset - span, y + h - 1 - i, x + w - inset, y + h - i, color);
            prevInset = inset;
        }
    }

    public static void drawShadow(GuiGraphicsExtractor g, int x, int y, int w, int h, int radius, int spread) {
        for (int i = spread; i >= 1; i--) {
            float t = 1.0f - (i / (float) (spread + 1));
            int alpha = Math.round(t * t * 42.0f);
            if (alpha <= 0) continue;
            fillRounded(g, x - i, y - i + 2, w + i * 2, h + i * 2, radius + i, (alpha << 24));
        }
    }

    public static void drawToggleSwitch(GuiGraphicsExtractor g, int x, int y, int w, int h, float progress, int accentRgb, int trackOffArgb) {
        int trackColor = ColorUtil.lerpArgb(trackOffArgb, ColorUtil.withAlpha(accentRgb, 0.95f), progress);
        int radius = h / 2;
        fillRounded(g, x, y, w, h, radius, trackColor);
        outlineRounded(g, x, y, w, h, radius, ColorUtil.withAlpha(progress > 0.5f ? ColorUtil.brighten(accentRgb, 0.2f) : 0xFFFFFF, progress > 0.5f ? 0.35f : 0.12f));

        int knobSize = h - 4;
        int travel = w - knobSize - 4;
        int knobX = x + 2 + Math.round(travel * progress);
        int knobY = y + 2;
        int knobColor = ColorUtil.lerpArgb(0xFFD0D5E2, 0xFFFFFFFF, progress);
        fillRounded(g, knobX, knobY, knobSize, knobSize, knobSize / 2, knobColor);
    }

    public static void drawClippedText(GuiGraphicsExtractor g, Font font, String text, int x, int y, int maxWidth, int color) {
        if (text == null || text.isEmpty() || maxWidth <= 4) return;
        String display = text;
        if (font.width(display) > maxWidth) {
            String ellipsis = "...";
            int ellipsisW = font.width(ellipsis);
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < display.length(); i++) {
                if (font.width(sb.toString() + display.charAt(i)) + ellipsisW > maxWidth) {
                    break;
                }
                sb.append(display.charAt(i));
            }
            display = sb + ellipsis;
        }
        g.text(font, display, x, y, color, false);
    }

    public static boolean isHovered(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
