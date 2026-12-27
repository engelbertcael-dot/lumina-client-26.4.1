package com.lumina.client.module;

public enum Category {
    FINDERS("Finders", "Block & world highlighters"),
    VISUALS("Visuals", "HUD overlays & display"),
    CLIENT("Client", "Interface & preferences");

    private final String displayName;
    private final String subtitle;

    Category(String displayName, String subtitle) {
        this.displayName = displayName;
        this.subtitle = subtitle;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getSubtitle() {
        return subtitle;
    }
}
