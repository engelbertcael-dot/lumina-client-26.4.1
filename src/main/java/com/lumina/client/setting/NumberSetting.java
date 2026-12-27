package com.lumina.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

import java.util.Locale;

public class NumberSetting extends Setting<Double> {
    private final double min;
    private final double max;
    private final double step;
    private final int decimals;
    private final String suffix;

    public NumberSetting(String id, String name, String description, String group,
                         double defaultValue, double min, double max, double step, int decimals, String suffix) {
        super(id, name, description, group, defaultValue);
        this.min = min;
        this.max = max;
        this.step = step;
        this.decimals = decimals;
        this.suffix = suffix == null ? "" : suffix;
        this.value = sanitize(defaultValue);
    }

    public double getMin() {
        return min;
    }

    public double getMax() {
        return max;
    }

    public double getStep() {
        return step;
    }

    public int getDecimals() {
        return decimals;
    }

    public String getSuffix() {
        return suffix;
    }

    public float getFloat() {
        return get().floatValue();
    }

    public int getInt() {
        return (int) Math.round(get());
    }

    public double getNormalized() {
        if (max <= min) return 0.0;
        return Math.clamp((get() - min) / (max - min), 0.0, 1.0);
    }

    public void setNormalized(double ratio) {
        double clampedRatio = Math.clamp(ratio, 0.0, 1.0);
        set(min + clampedRatio * (max - min));
    }

    public String formatValue() {
        if (decimals <= 0) {
            return String.format(Locale.ROOT, "%d%s", Math.round(get()), suffix);
        }
        return String.format(Locale.ROOT, "%." + decimals + "f%s", get(), suffix);
    }

    @Override
    protected Double sanitize(Double candidate) {
        if (candidate == null || Double.isNaN(candidate)) {
            return getDefaultValue();
        }
        double clamped = Math.clamp(candidate, min, max);
        if (step > 0.0) {
            clamped = min + Math.round((clamped - min) / step) * step;
            clamped = Math.clamp(clamped, min, max);
        }
        double factor = Math.pow(10.0, Math.max(decimals, 2));
        return Math.round(clamped * factor) / factor;
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
            set(element.getAsDouble());
        }
    }
}
