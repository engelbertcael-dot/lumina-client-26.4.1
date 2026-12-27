package com.lumina.client.setting;

import com.google.gson.JsonElement;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

public abstract class Setting<T> {
    private final String id;
    private final String name;
    private final String description;
    private final String group;
    private final T defaultValue;
    protected T value;
    private BooleanSupplier visibility = () -> true;
    private Consumer<T> onChange;

    protected Setting(String id, String name, String description, String group, T defaultValue) {
        this.id = id;
        this.name = name;
        this.description = description;
        this.group = group;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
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

    public String getGroup() {
        return group;
    }

    public T getDefaultValue() {
        return defaultValue;
    }

    public T get() {
        return value;
    }

    public void set(T newValue) {
        T clamped = sanitize(newValue);
        if (!Objects.equals(this.value, clamped)) {
            this.value = clamped;
            if (onChange != null) {
                onChange.accept(this.value);
            }
        }
    }

    protected T sanitize(T candidate) {
        return candidate == null ? defaultValue : candidate;
    }

    public void reset() {
        set(defaultValue);
    }

    public boolean isVisible() {
        return visibility == null || visibility.getAsBoolean();
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S visibleWhen(BooleanSupplier supplier) {
        this.visibility = supplier;
        return (S) this;
    }

    @SuppressWarnings("unchecked")
    public <S extends Setting<T>> S onChange(Consumer<T> callback) {
        this.onChange = callback;
        return (S) this;
    }

    public abstract JsonElement toJson();

    public abstract void fromJson(JsonElement element);
}
