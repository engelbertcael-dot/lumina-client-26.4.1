package com.lumina.client.util;

import java.awt.Color;

public final class ColorUtil {
    private ColorUtil() {
    }

    public static int withAlpha(int rgb, float alpha) {
        int a = Math.clamp(Math.round(alpha * 255.0f), 0, 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    public static int withAlphaInt(int rgb, int alpha) {
        int a = Math.clamp(alpha, 0, 255);
        return (a << 24) | (rgb & 0x00FFFFFF);
    }

    public static int lerpRgb(int c1, int c2, float t) {
        float clamped = Math.clamp(t, 0.0f, 1.0f);
        int r1 = (c1 >> 16) & 0xFF;
        int g1 = (c1 >> 8) & 0xFF;
        int b1 = c1 & 0xFF;

        int r2 = (c2 >> 16) & 0xFF;
        int g2 = (c2 >> 8) & 0xFF;
        int b2 = c2 & 0xFF;

        int r = Math.round(r1 + (r2 - r1) * clamped);
        int g = Math.round(g1 + (g2 - g1) * clamped);
        int b = Math.round(b1 + (b2 - b1) * clamped);
        return (r << 16) | (g << 8) | b;
    }

    public static int lerpArgb(int c1, int c2, float t) {
        float clamped = Math.clamp(t, 0.0f, 1.0f);
        int a1 = (c1 >>> 24) & 0xFF;
        int a2 = (c2 >>> 24) & 0xFF;
        int a = Math.round(a1 + (a2 - a1) * clamped);
        return (a << 24) | lerpRgb(c1, c2, clamped);
    }

    public static int rainbowRgb(double speed, double offset) {
        double seconds = System.currentTimeMillis() / 1000.0;
        float hue = (float) ((seconds * 0.22 * speed + offset) % 1.0);
        if (hue < 0.0f) hue += 1.0f;
        return Color.HSBtoRGB(hue, 0.78f, 1.0f) & 0x00FFFFFF;
    }

    public static float pulseFactor(double speed) {
        double seconds = System.currentTimeMillis() / 1000.0;
        return 0.55f + 0.45f * (float) (0.5 + 0.5 * Math.sin(seconds * 3.2 * speed));
    }

    public static int brighten(int rgb, float amount) {
        return lerpRgb(rgb, 0xFFFFFF, amount);
    }

    public static int darken(int rgb, float amount) {
        return lerpRgb(rgb, 0x000000, amount);
    }
}
