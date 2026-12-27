package com.lumina.client;

import com.lumina.client.config.ConfigManager;
import com.lumina.client.gui.ClickGuiScreen;
import com.lumina.client.module.Module;
import com.lumina.client.module.ModuleManager;
import com.lumina.client.module.impl.ClickGuiModule;
import com.lumina.client.module.impl.HudModule;
import com.lumina.client.module.impl.SpawnerFinderModule;
import com.lumina.client.module.impl.StorageFinderModule;
import com.lumina.client.render.FinderRenderer;
import com.lumina.client.render.HudRenderer;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;

public class LuminaClient implements ClientModInitializer {
    public static final String MOD_ID = "lumina";
    public static final Logger LOGGER = LoggerFactory.getLogger("LuminaClient");

    private static LuminaClient instance;

    private ModuleManager moduleManager;
    private ConfigManager configManager;
    private ClickGuiModule clickGuiModule;
    private KeyMapping openGuiKey;

    private final Set<Integer> pressedModuleKeys = new HashSet<>();

    public static LuminaClient getInstance() {
        return instance;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        LOGGER.info("Initializing Lumina Client for Minecraft 26.4.1");

        moduleManager = new ModuleManager();
        moduleManager.register(new StorageFinderModule());
        moduleManager.register(new SpawnerFinderModule());
        moduleManager.register(new HudModule());
        clickGuiModule = moduleManager.register(new ClickGuiModule());

        configManager = new ConfigManager(moduleManager);
        configManager.load();

        KeyMapping.Category keyCategory = KeyMapping.Category.register(
                Identifier.fromNamespaceAndPath(MOD_ID, "client")
        );
        openGuiKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
                "key.lumina.open_gui",
                InputConstants.Type.KEYBOARD,
                InputConstants.KEY_RSHIFT,
                keyCategory
        ));

        FinderRenderer.register();
        HudRenderer.register();

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    private void onClientTick(Minecraft mc) {
        if (mc.player == null || mc.level == null) {
            pressedModuleKeys.clear();
            return;
        }

        while (openGuiKey.consumeClick()) {
            if (mc.gui.screen() == null) {
                mc.gui.setScreen(new ClickGuiScreen());
            } else if (mc.gui.screen() instanceof ClickGuiScreen) {
                mc.gui.setScreen(null);
            }
        }

        if (mc.gui.screen() != null) {
            pressedModuleKeys.clear();
            return;
        }

        for (Module module : moduleManager.getModules()) {
            if (!module.isToggleable()) continue;
            int key = module.getKeyCode();
            if (key < 0) continue;

            boolean isDown = InputConstants.isKeyDown(key);
            if (isDown && pressedModuleKeys.add(key)) {
                module.toggle();
                configManager.save();
            } else if (!isDown) {
                pressedModuleKeys.remove(key);
            }
        }
    }

    public ModuleManager getModuleManager() {
        return moduleManager;
    }

    public ConfigManager getConfigManager() {
        return configManager;
    }

    public ClickGuiModule getClickGuiModule() {
        return clickGuiModule;
    }

    public boolean matchesOpenGuiKey(net.minecraft.client.input.KeyEvent event) {
        return openGuiKey != null && openGuiKey.matches(event);
    }
}
