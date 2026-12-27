package com.lumina.client.module;

import com.lumina.client.setting.BooleanSetting;
import com.lumina.client.setting.ColorSetting;
import com.lumina.client.setting.ModeSetting;
import com.lumina.client.setting.NumberSetting;
import com.lumina.client.setting.Setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public abstract class Module {
    private final String id;
    private final String name;
    private final String description;
    private final Category category;
    private final boolean toggleable;
    private boolean enabled;
    private int keyCode = -1;
    private final List<Setting<?>> settings = new ArrayList<>();

    protected Module(String id, String name, String description, Category category, boolean defaultEnabled, boolean toggleable) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.category = category;
        this.enabled = defaultEnabled;
        this.toggleable = toggleable;
    }

    protected Module(String id, String name, String description, Category category, boolean defaultEnabled) {
        this(id, name, description, category, defaultEnabled, true);
    }

    protected <S extends Setting<?>> S addSetting(S setting) {
        settings.add(setting);
        return setting;
    }

    protected BooleanSetting boolSetting(String id, String name, String description, String group, boolean defaultValue) {
        return addSetting(new BooleanSetting(id, name, description, group, defaultValue));
    }

    protected NumberSetting numSetting(String id, String name, String description, String group,
                                       double defaultValue, double min, double max, double step, int decimals, String suffix) {
        return addSetting(new NumberSetting(id, name, description, group, defaultValue, min, max, step, decimals, suffix));
    }

    protected <E extends Enum<E>> ModeSetting<E> modeSetting(String id, String name, String description, String group, E defaultValue) {
        return addSetting(new ModeSetting<>(id, name, description, group, defaultValue));
    }

    protected ColorSetting colorSetting(String id, String name, String description, String group, int defaultRgb) {
        return addSetting(new ColorSetting(id, name, description, group, defaultRgb));
    }

    public String getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public Category getCategory() {
        return category;
    }

    public boolean isToggleable() {
        return toggleable;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        if (!toggleable) return;
        if (this.enabled == enabled) return;
        this.enabled = enabled;
        if (enabled) {
            onEnable();
        } else {
            onDisable();
        }
    }

    public void toggle() {
        setEnabled(!enabled);
    }

    public int getKeyCode() {
        return keyCode;
    }

    public void setKeyCode(int keyCode) {
        this.keyCode = keyCode;
    }

    public List<Setting<?>> getSettings() {
        return Collections.unmodifiableList(settings);
    }

    public void resetSettings() {
        for (Setting<?> setting : settings) {
            setting.reset();
        }
    }

    public String getHudInfo() {
        return "";
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }
}
