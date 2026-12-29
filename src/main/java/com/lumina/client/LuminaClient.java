package com.lumina.client;

import com.lumina.client.config.ConfigManager;
import com.lumina.client.gui.ClickGuiScreen;
import com.lumina.client.module.Module;
import com.lumina.client.module.ModuleManager;
import com.lumina.client.module.impl.BaseFinderModule;
import com.lumina.client.module.impl.ClickGuiModule;
import com.lumina.client.module.impl.DebrisFinderModule;
import com.lumina.client.module.impl.FreecamModule;
import com.lumina.client.module.impl.HudModule;
import com.lumina.client.module.impl.SoundFinderModule;
import com.lumina.client.module.impl.SpawnerFinderModule;
import com.lumina.client.module.impl.StorageFinderModule;
import com.lumina.client.render.FinderRenderer;
import com.lumina.client.render.HudRenderer;
import com.lumina.client.world.BaseDetector;
import com.lumina.client.world.DebrisScanner;
import com.lumina.client.world.FreecamController;
import com.lumina.client.world.SoundTracker;
import com.lumina.client.world.WorldDiscoveryCache;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientChunkEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;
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
    private WorldDiscoveryCache discoveryCache;
    private SoundTracker soundTracker;
    private BaseDetector baseDetector;
    private DebrisScanner debrisScanner;
    private FreecamController freecamController;
    private KeyMapping openGuiKey;

    private final Set<Integer> pressedModuleKeys = new HashSet<>();
    private boolean wasGuiKeyDown = false;
    private boolean pendingOpenGui = false;

    public static LuminaClient getInstance() {
        return instance;
    }

    @Override
    public void onInitializeClient() {
        instance = this;
        LOGGER.info("Initializing Lumina Client 2.8.0 for Minecraft 26.4.1");

        discoveryCache = new WorldDiscoveryCache();
        soundTracker = new SoundTracker();
        baseDetector = new BaseDetector();
        debrisScanner = new DebrisScanner();
        freecamController = new FreecamController();

        moduleManager = new ModuleManager();
        moduleManager.register(new StorageFinderModule());
        moduleManager.register(new SpawnerFinderModule());
        moduleManager.register(new BaseFinderModule());
        moduleManager.register(new DebrisFinderModule());
        moduleManager.register(new SoundFinderModule());
        moduleManager.register(new FreecamModule());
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
        ), KeyMappingContext.IN_GAME);

        ClientChunkEvents.CHUNK_LOAD.register((level, chunk) -> {
            discoveryCache.onChunkLoad(level, chunk);
            baseDetector.onChunkLoad(level, chunk);
            debrisScanner.onChunkLoad(level, chunk);
        });
        ClientChunkEvents.CHUNK_UNLOAD.register((level, chunk) -> {
            discoveryCache.onChunkUnload(level, chunk);
            baseDetector.onChunkUnload(level, chunk);
            debrisScanner.onChunkUnload(level, chunk);
        });

        FinderRenderer.register();
        HudRenderer.register();
        registerCommands();

        ClientTickEvents.END_CLIENT_TICK.register(this::onClientTick);
    }

    private void registerCommands() {
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, buildContext) -> dispatcher.register(
                ClientCommands.literal("lumina")
                        .executes(ctx -> {
                            pendingOpenGui = true;
                            return 1;
                        })
                        .then(ClientCommands.literal("gui").executes(ctx -> {
                            pendingOpenGui = true;
                            return 1;
                        }))
                        .then(ClientCommands.literal("clear").executes(ctx -> {
                            discoveryCache.clear();
                            soundTracker.clear();
                            baseDetector.clear();
                            debrisScanner.clear();
                            ctx.getSource().sendFeedback(Component.literal("[Lumina] ")
                                    .withStyle(ChatFormatting.LIGHT_PURPLE)
                                    .append(Component.literal("Cleared discovery, base, debris & sound cache.").withStyle(ChatFormatting.WHITE)));
                            return 1;
                        }))
                        .then(ClientCommands.literal("nearest").executes(ctx -> {
                            sendNearestReport(ctx.getSource());
                            return 1;
                        }))
                        .then(ClientCommands.literal("toggle")
                                .then(ClientCommands.literal("storagefinder").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), StorageFinderModule.class)))
                                .then(ClientCommands.literal("spawnerfinder").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), SpawnerFinderModule.class)))
                                .then(ClientCommands.literal("basefinder").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), BaseFinderModule.class)))
                                .then(ClientCommands.literal("debrisfinder").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), DebrisFinderModule.class)))
                                .then(ClientCommands.literal("soundfinder").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), SoundFinderModule.class)))
                                .then(ClientCommands.literal("freecam").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), FreecamModule.class)))
                                .then(ClientCommands.literal("hud").executes(ctx -> toggleModuleFromCmd(ctx.getSource(), HudModule.class)))
                        )
        ));
    }

    private int toggleModuleFromCmd(FabricClientCommandSource source, Class<? extends Module> clazz) {
        Module mod = moduleManager.get(clazz);
        if (mod == null) return 0;
        mod.toggle();
        configManager.save();
        source.sendFeedback(Component.literal("[Lumina] ")
                .withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal(mod.getName() + " is now ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(mod.isEnabled() ? "ON" : "OFF")
                        .withStyle(mod.isEnabled() ? ChatFormatting.GREEN : ChatFormatting.RED)));
        return 1;
    }

    private void sendNearestReport(FabricClientCommandSource source) {
        Vec3 pos = source.getPosition();
        StorageFinderModule storageMod = moduleManager.get(StorageFinderModule.class);
        SpawnerFinderModule spawnerMod = moduleManager.get(SpawnerFinderModule.class);
        SoundFinderModule soundMod = moduleManager.get(SoundFinderModule.class);
        DebrisFinderModule debrisMod = moduleManager.get(DebrisFinderModule.class);

        WorldDiscoveryCache.StashCluster stash = discoveryCache.findNearestStash(pos);
        WorldDiscoveryCache.CachedStorage storage = discoveryCache.findNearestStorage(pos, storageMod);
        WorldDiscoveryCache.CachedSpawner spawner = discoveryCache.findNearestSpawner(pos, spawnerMod);
        BaseDetector.SuspectedBase base = baseDetector.findNearestBase(pos);
        DebrisScanner.DebrisVein debris = debrisScanner.findNearestVein(pos, debrisMod);
        SoundTracker.BaseHotspot soundBase = soundMod != null ? soundTracker.findNearestHotspot(pos, soundMod.baseHotspotThreshold.getInt()) : null;
        SoundTracker.SoundPing soundPing = soundTracker.findNearestPing(pos, soundMod);

        if (stash == null && storage == null && spawner == null && base == null && debris == null && soundBase == null && soundPing == null) {
            source.sendFeedback(Component.literal("[Lumina] ")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal("No bases, debris, storages, spawners, or sound pings detected yet.").withStyle(ChatFormatting.GRAY)));
            return;
        }
        if (debris != null) {
            BlockPos p = debris.anchor();
            int d = (int) Math.round(pos.distanceTo(debris.center()));
            source.sendFeedback(Component.literal("[Lumina] Nearest Ancient Debris (x" + debris.size() + "): ")
                    .withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m)").withStyle(ChatFormatting.AQUA)));
        }
        if (base != null) {
            BlockPos p = base.anchor();
            int d = (int) Math.round(pos.distanceTo(base.center()));
            String detail = (base.statusReason() != null && !base.statusReason().isEmpty())
                    ? (base.statusReason() + " | " + base.evidenceSummary())
                    : base.evidenceSummary();
            source.sendFeedback(Component.literal("[Lumina] Nearest " + base.tier().label + " Base [" + base.status().badge + "] (" + base.depth() + "m deep): ")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m) — " + detail).withStyle(ChatFormatting.AQUA)));
        }
        if (stash != null) {
            BlockPos p = stash.anchor();
            int d = (int) Math.round(pos.distanceTo(stash.center()));
            source.sendFeedback(Component.literal("[Lumina] Nearest Stash (" + stash.count() + "): ")
                    .withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m)").withStyle(ChatFormatting.AQUA)));
        }
        if (storage != null) {
            BlockPos p = storage.pos();
            int d = (int) Math.round(pos.distanceTo(storage.center()));
            source.sendFeedback(Component.literal("[Lumina] Nearest " + storage.kind().label + ": ")
                    .withStyle(ChatFormatting.YELLOW)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m)").withStyle(ChatFormatting.AQUA)));
        }
        if (spawner != null) {
            BlockPos p = spawner.pos();
            int d = (int) Math.round(pos.distanceTo(spawner.center()));
            source.sendFeedback(Component.literal("[Lumina] Nearest " + spawner.mobLabel() + ": ")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m)").withStyle(ChatFormatting.AQUA)));
        }
        if (soundBase != null) {
            BlockPos p = soundBase.anchor();
            int d = (int) Math.round(pos.distanceTo(soundBase.center()));
            source.sendFeedback(Component.literal("[Lumina] Nearest Sound Base (" + soundBase.hitCount() + "x): ")
                    .withStyle(ChatFormatting.GOLD)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m)").withStyle(ChatFormatting.AQUA)));
        }
        if (soundPing != null) {
            BlockPos p = soundPing.blockPos();
            int d = (int) Math.round(pos.distanceTo(soundPing.pos()));
            source.sendFeedback(Component.literal("[Lumina] Nearest " + soundPing.category().label + " Sound (" + soundPing.soundName() + "): ")
                    .withStyle(ChatFormatting.AQUA)
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ() + " (" + d + "m)").withStyle(ChatFormatting.YELLOW)));
        }
    }

    private void onClientTick(Minecraft mc) {
        discoveryCache.onClientTick(mc);
        soundTracker.onClientTick(mc);
        baseDetector.onClientTick(mc);
        debrisScanner.onClientTick(mc);
        freecamController.onClientTick(mc);

        if (pendingOpenGui) {
            pendingOpenGui = false;
            mc.gui.setScreen(new ClickGuiScreen());
            return;
        }

        if (mc.player == null || mc.level == null) {
            pressedModuleKeys.clear();
            wasGuiKeyDown = false;
            return;
        }

        // Primary KeyMapping check
        boolean openTriggered = false;
        while (openGuiKey.consumeClick()) {
            openTriggered = true;
        }

        // Reliable direct keyboard fallback so Right Shift (or rebound key) never fails due to keybind conflicts
        InputConstants.Key boundKey = KeyMappingHelper.getBoundKeyOf(openGuiKey);
        boolean keyDownNow = false;
        if (boundKey != null && boundKey.getType() == InputConstants.Type.KEYBOARD && boundKey.getValue() > 0) {
            keyDownNow = InputConstants.isKeyDown(boundKey.getValue());
        }
        if (mc.gui.screen() == null && keyDownNow && !wasGuiKeyDown) {
            openTriggered = true;
        }
        wasGuiKeyDown = keyDownNow;

        if (openTriggered) {
            if (mc.gui.screen() == null) {
                mc.gui.setScreen(new ClickGuiScreen());
            } else if (mc.gui.screen() instanceof ClickGuiScreen) {
                mc.gui.setScreen(null);
            }
            return;
        }

        if (mc.gui.screen() != null) {
            pressedModuleKeys.clear();
            return;
        }

        for (Module module : moduleManager.getModules()) {
            if (!module.isToggleable()) continue;
            int key = module.getKeyCode();
            if (key <= 0) continue;

            boolean isDown = InputConstants.isKeyDown(key);
            if (isDown && pressedModuleKeys.add(key)) {
                module.toggle();
                configManager.save();
            } else if (!isDown) {
                pressedModuleKeys.remove(key);
            }
        }
    }

    public void markGuiClosedFromKey() {
        wasGuiKeyDown = true;
    }

    public String getOpenGuiKeyName() {
        if (openGuiKey == null) return "RShift";
        try {
            String raw = openGuiKey.getTranslatedKeyMessage().getString();
            if (raw.equalsIgnoreCase("Right Shift")) return "RShift";
            if (raw.equalsIgnoreCase("Left Shift")) return "LShift";
            return raw.length() > 10 ? raw.substring(0, 10) : raw;
        } catch (Exception e) {
            return "RShift";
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

    public WorldDiscoveryCache getDiscoveryCache() {
        return discoveryCache;
    }

    public SoundTracker getSoundTracker() {
        return soundTracker;
    }

    public BaseDetector getBaseDetector() {
        return baseDetector;
    }

    public DebrisScanner getDebrisScanner() {
        return debrisScanner;
    }

    public FreecamController getFreecamController() {
        return freecamController;
    }

    public boolean matchesOpenGuiKey(KeyEvent event) {
        return openGuiKey != null && openGuiKey.matches(event);
    }
}
