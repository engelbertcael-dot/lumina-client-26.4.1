package com.lumina.client.setting;

import com.google.gson.JsonElement;
import com.google.gson.JsonPrimitive;

public class ModeSetting<E extends Enum<E>> extends Setting<E> {
    private final Class<E> enumClass;
    private final E[] constants;

    public ModeSetting(String id, String name, String description, String group, E defaultValue) {
        super(id, name, description, group, defaultValue);
        this.enumClass = defaultValue.getDeclaringClass();
        this.constants = enumClass.getEnumConstants();
    }

    public E[] getModes() {
        return constants;
    }

    public int getIndex() {
        E current = get();
        for (int i = 0; i < constants.length; i++) {
            if (constants[i] == current) return i;
        }
        return 0;
    }

    public void next() {
        set(constants[(getIndex() + 1) % constants.length]);
    }

    public void previous() {
        set(constants[(getIndex() - 1 + constants.length) % constants.length]);
    }

    public String getDisplayName() {
        return formatEnum(get());
    }

    public static String formatEnum(Enum<?> e) {
        String raw = e.name().replace('_', ' ').toLowerCase();
        StringBuilder sb = new StringBuilder(raw.length());
        boolean cap = true;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == ' ') {
                cap = true;
                sb.append(c);
            } else if (cap) {
                sb.append(Character.toUpperCase(c));
                cap = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    @Override
    public JsonElement toJson() {
        return new JsonPrimitive(get().name());
    }

    @Override
    public void fromJson(JsonElement element) {
        if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            String raw = element.getAsString();
            for (E constant : constants) {
                if (constant.name().equalsIgnoreCase(raw)) {
                    set(constant);
                    return;
                }
            }
        }
    }
}
