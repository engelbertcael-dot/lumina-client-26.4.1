package com.lumina.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.lumina.client.LuminaClient;
import com.lumina.client.module.Module;
import com.lumina.client.module.ModuleManager;
import com.lumina.client.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class ConfigManager {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private final Path configPath;
    private final ModuleManager moduleManager;

    private int guiX = -1;
    private int guiY = -1;

    public ConfigManager(ModuleManager moduleManager) {
        this.moduleManager = moduleManager;
        this.configPath = FabricLoader.getInstance().getConfigDir().resolve("lumina-client.json");
    }

    public int getGuiX() {
        return guiX;
    }

    public int getGuiY() {
        return guiY;
    }

    public void setGuiPosition(int x, int y) {
        this.guiX = x;
        this.guiY = y;
    }

    public void load() {
        if (!Files.exists(configPath)) {
            save();
            return;
        }
        try {
            String raw = Files.readString(configPath, StandardCharsets.UTF_8);
            JsonElement parsed = JsonParser.parseString(raw);
            if (!parsed.isJsonObject()) return;
            JsonObject root = parsed.getAsJsonObject();

            if (root.has("gui") && root.get("gui").isJsonObject()) {
                JsonObject guiObj = root.getAsJsonObject("gui");
                if (guiObj.has("x")) guiX = guiObj.get("x").getAsInt();
                if (guiObj.has("y")) guiY = guiObj.get("y").getAsInt();
            }

            if (root.has("modules") && root.get("modules").isJsonObject()) {
                JsonObject modulesObj = root.getAsJsonObject("modules");
                for (Module module : moduleManager.getModules()) {
                    if (!modulesObj.has(module.getId()) || !modulesObj.get(module.getId()).isJsonObject()) {
                        continue;
                    }
                    JsonObject modObj = modulesObj.getAsJsonObject(module.getId());
                    if (modObj.has("enabled") && module.isToggleable() && !module.getId().equals("freecam")) {
                        module.setEnabled(modObj.get("enabled").getAsBoolean());
                    }
                    if (modObj.has("keyCode")) {
                        module.setKeyCode(modObj.get("keyCode").getAsInt());
                    }
                    if (modObj.has("settings") && modObj.get("settings").isJsonObject()) {
                        JsonObject settingsObj = modObj.getAsJsonObject("settings");
                        for (Setting<?> setting : module.getSettings()) {
                            if (settingsObj.has(setting.getId())) {
                                setting.fromJson(settingsObj.get(setting.getId()));
                            }
                        }
                    }
                }
            }
        } catch (Exception e) {
            LuminaClient.LOGGER.error("Failed to load Lumina Client config", e);
        }
    }

    public void save() {
        try {
            Files.createDirectories(configPath.getParent());
            JsonObject root = new JsonObject();

            JsonObject guiObj = new JsonObject();
            guiObj.addProperty("x", guiX);
            guiObj.addProperty("y", guiY);
            root.add("gui", guiObj);

            JsonObject modulesObj = new JsonObject();
            for (Module module : moduleManager.getModules()) {
                JsonObject modObj = new JsonObject();
                modObj.addProperty("enabled", module.isEnabled());
                modObj.addProperty("keyCode", module.getKeyCode());

                JsonObject settingsObj = new JsonObject();
                for (Setting<?> setting : module.getSettings()) {
                    settingsObj.add(setting.getId(), setting.toJson());
                }
                modObj.add("settings", settingsObj);
                modulesObj.add(module.getId(), modObj);
            }
            root.add("modules", modulesObj);

            Files.writeString(configPath, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            LuminaClient.LOGGER.error("Failed to save Lumina Client config", e);
        }
    }
}
