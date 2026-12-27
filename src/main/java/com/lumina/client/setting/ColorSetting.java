package com.lumina.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.awt.Color;
import java.util.Locale;

public class ColorSetting extends Setting<Integer> {
    public ColorSetting(String id, String name, String description, String group, int defaultRgb) {
        super(id, name, description, group, defaultRgb & 0x00FFFFFF);
    }

    public int getRgb() {
        return get() & 0x00FFFFFF;
    }

    public int getArgb(float alpha) {
        int a = Math.clamp(Math.round(alpha * 255.0f), 0, 255);
        return (a << 24) | getRgb();
    }

    public float getRedF() {
        return ((getRgb() >> 16) & 0xFF) / 255.0f;
    }

    public float getGreenF() {
        return ((getRgb() >> 8) & 0xFF) / 255.0f;
    }

    public float getBlueF() {
        return (getRgb() & 0xFF) / 255.0f;
    }

    public float[] getHsb() {
        int rgb = getRgb();
        return Color.RGBtoHSB((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF, null);
    }

    public void setHsb(float hue, float saturation, float brightness) {
        float h = hue - (float) Math.floor(hue);
        float s = Math.clamp(saturation, 0.0f, 1.0f);
        float b = Math.clamp(brightness, 0.0f, 1.0f);
        set(Color.HSBtoRGB(h, s, b) & 0x00FFFFFF);
    }

    public String toHex() {
        return String.format(Locale.ROOT, "#%06X", getRgb());
    }

    @Override
    protected Integer sanitize(Integer candidate) {
        return candidate == null ? getDefaultValue() : (candidate & 0x00FFFFFF);
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(toHex());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element == null || !element.isJsonPrimitive()) return;
        if (element.getAsJsonPrimitive().isString()) {
            String hex = element.getAsString().trim();
            if (hex.startsWith("#")) hex = hex.substring(1);
            try {
                set(Integer.parseInt(hex, 16) & 0x00FFFFFF);
            } catch (NumberFormatException ignored) {
            }
        } else if (element.getAsJsonPrimitive().isNumber()) {
            set(element.getAsInt() & 0x00FFFFFF);
        }
    }
}
