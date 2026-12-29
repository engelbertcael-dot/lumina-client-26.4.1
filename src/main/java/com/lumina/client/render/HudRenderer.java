package com.lumina.client.render;

import com.lumina.client.LuminaClient;
import com.lumina.client.gui.UiDraw;
import com.lumina.client.module.Module;
import com.lumina.client.module.impl.BaseFinderModule;
import com.lumina.client.module.impl.ClickGuiModule;
import com.lumina.client.module.impl.DebrisFinderModule;
import com.lumina.client.module.impl.FreecamModule;
import com.lumina.client.module.impl.HudModule;
import com.lumina.client.module.impl.SoundFinderModule;
import com.lumina.client.module.impl.SpawnerFinderModule;
import com.lumina.client.module.impl.StorageFinderModule;
import com.lumina.client.util.ColorUtil;
import com.lumina.client.world.BaseDetector;
import com.lumina.client.world.DebrisScanner;
import com.lumina.client.world.FreecamController;
import com.lumina.client.world.SoundTracker;
import com.lumina.client.world.WorldDiscoveryCache;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public final class HudRenderer {
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};

    private record RadarRow(String arrow, String title, String meta, int dotColor) {
    }

    private HudRenderer() {
    }

    public static void register() {
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(LuminaClient.MOD_ID, "hud_overlay"),
                HudRenderer::extractHud
        );
    }

    private static void extractHud(GuiGraphicsExtractor g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;

        HudModule hud = LuminaClient.getInstance().getModuleManager().get(HudModule.class);
        if (hud == null || !hud.isEnabled()) return;

        ClickGuiModule guiMod = LuminaClient.getInstance().getClickGuiModule();
        ClickGuiModule.ThemePreset theme = guiMod.theme.get();
        int accent = guiMod.accentColor.getRgb();
        float bgAlpha = hud.backgroundOpacity.getFloat() / 100.0f;
        Font font = mc.font;

        int leftY = 8;

        // Top-left watermark pill with active keybind hint
        if (hud.showWatermark.get()) {
            String title = "LUMINA";
            String ver = "2.8";
            String keyHint = "[" + LuminaClient.getInstance().getOpenGuiKeyName() + "]";
            int padX = 7;
            int w = padX * 2 + font.width(title) + 5 + font.width(ver) + 6 + font.width(keyHint) + 4;
            int h = 18;
            int x = 8;

            if (bgAlpha > 0.02f) {
                UiDraw.fillRounded(g, x, leftY, w, h, 5, ColorUtil.withAlpha(theme.bgBase, bgAlpha));
                UiDraw.outlineRounded(g, x, leftY, w, h, 5, ColorUtil.withAlpha(theme.border, Math.min(0.85f, bgAlpha)));
            }
            UiDraw.fillRounded(g, x + 2, leftY + 4, 2, h - 8, 1, ColorUtil.withAlpha(accent, 1.0f));
            int tx = x + padX + 2;
            g.text(font, title, tx, leftY + 5, ColorUtil.withAlpha(theme.textPrimary, 1.0f), false);
            tx += font.width(title) + 5;
            g.text(font, ver, tx, leftY + 5, ColorUtil.withAlpha(ColorUtil.brighten(accent, 0.35f), 0.95f), false);
            tx += font.width(ver) + 6;
            g.text(font, keyHint, tx, leftY + 5, ColorUtil.withAlpha(theme.textMuted, 0.85f), false);

            leftY += h + 5;
        }

        // Active Freecam camera-coordinates banner
        FreecamController freecam = LuminaClient.getInstance().getFreecamController();
        FreecamModule freecamMod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);
        if (freecam != null && freecam.isActive() && freecamMod != null) {
            Vec3 fcPos = freecam.getPosition();
            int dist = (int) Math.round(fcPos.distanceTo(mc.player.getEyePosition()));
            String fcText = String.format("FREECAM  %d, %d, %d  (%dm from body)",
                    (int) Math.floor(fcPos.x), (int) Math.floor(fcPos.y), (int) Math.floor(fcPos.z), dist);
            int fcW = font.width(fcText) + 16;
            int fcH = 16;
            int fcColor = freecamMod.bodyMarkerColor.getRgb();
            if (bgAlpha > 0.02f) {
                UiDraw.fillRounded(g, 8, leftY, fcW, fcH, 4, ColorUtil.withAlpha(theme.bgBase, bgAlpha));
                UiDraw.outlineRounded(g, 8, leftY, fcW, fcH, 4, ColorUtil.withAlpha(fcColor, 0.72f));
            }
            UiDraw.fillRounded(g, 10, leftY + 3, 2, fcH - 6, 1, ColorUtil.withAlpha(fcColor, 1.0f));
            g.text(font, fcText, 16, leftY + 4, ColorUtil.withAlpha(ColorUtil.brighten(fcColor, 0.35f), 1.0f), false);
            leftY += fcH + 5;
        }

        // Nearest-Target Directional Compass Radar
        if (hud.showNearestRadar.get()) {
            WorldDiscoveryCache cache = LuminaClient.getInstance().getDiscoveryCache();
            SoundTracker soundTracker = LuminaClient.getInstance().getSoundTracker();
            BaseDetector baseDetector = LuminaClient.getInstance().getBaseDetector();
            DebrisScanner debrisScanner = LuminaClient.getInstance().getDebrisScanner();
            StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
            SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);
            SoundFinderModule soundMod = LuminaClient.getInstance().getModuleManager().get(SoundFinderModule.class);
            BaseFinderModule baseMod = LuminaClient.getInstance().getModuleManager().get(BaseFinderModule.class);
            DebrisFinderModule debrisMod = LuminaClient.getInstance().getModuleManager().get(DebrisFinderModule.class);

            Vec3 playerPos = mc.player.position();
            float playerYaw = mc.player.getYRot();

            List<RadarRow> rows = new ArrayList<>();

            if (debrisMod != null && debrisMod.isEnabled() && debrisScanner != null) {
                DebrisScanner.DebrisVein nearestDebris = debrisScanner.findNearestVein(playerPos, debrisMod);
                if (nearestDebris != null) {
                    String label = "Ancient Debris" + (nearestDebris.size() > 1 ? " (x" + nearestDebris.size() + ")" : "");
                    rows.add(buildRow(playerPos, playerYaw, nearestDebris.center(), nearestDebris.anchor(),
                            label, debrisMod.debrisColor.getRgb()));
                }
            }

            if (baseMod != null && baseMod.isEnabled() && baseDetector != null) {
                BaseDetector.SuspectedBase nearestBase = baseDetector.findNearestBase(playerPos);
                if (nearestBase != null) {
                    String titleLabel = nearestBase.status() == BaseFinderModule.BaseStatus.NATURAL_HINT
                            ? "Natural Clue"
                            : (nearestBase.tier().label + " Base [" + nearestBase.status().badge + "]");
                    rows.add(buildRow(playerPos, playerYaw, nearestBase.center(), nearestBase.anchor(),
                            titleLabel, baseMod.getColorForBase(nearestBase.tier(), nearestBase.status())));
                }
            }

            if (storageMod != null && storageMod.isEnabled()) {
                if (storageMod.highlightStashes.get()) {
                    WorldDiscoveryCache.StashCluster stash = cache.findNearestStash(playerPos);
                    if (stash != null) {
                        rows.add(buildRow(playerPos, playerYaw, stash.center(), stash.anchor(),
                                "Stash (" + stash.count() + ")", storageMod.stashColor.getRgb()));
                    }
                }
                WorldDiscoveryCache.CachedStorage nearestStorage = cache.findNearestStorage(playerPos, storageMod);
                if (nearestStorage != null) {
                    rows.add(buildRow(playerPos, playerYaw, nearestStorage.center(), nearestStorage.pos(),
                            nearestStorage.kind().label, storageMod.getColorForKind(nearestStorage.kind())));
                }
            }

            if (spawnerMod != null && spawnerMod.isEnabled()) {
                WorldDiscoveryCache.CachedSpawner nearestSpawner = cache.findNearestSpawner(playerPos, spawnerMod);
                if (nearestSpawner != null) {
                    int color = nearestSpawner.trial() ? spawnerMod.trialSpawnerColor.getRgb() : spawnerMod.spawnerColor.getRgb();
                    rows.add(buildRow(playerPos, playerYaw, nearestSpawner.center(), nearestSpawner.pos(),
                            nearestSpawner.mobLabel(), color));
                }
            }

            if (soundMod != null && soundMod.isEnabled() && soundTracker != null) {
                SoundTracker.BaseHotspot hotspot = soundMod.rememberBaseHotspots.get()
                        ? soundTracker.findNearestHotspot(playerPos, soundMod.baseHotspotThreshold.getInt())
                        : null;
                if (hotspot != null) {
                    rows.add(buildRow(playerPos, playerYaw, hotspot.center(), hotspot.anchor(),
                            "Sound Base (" + hotspot.hitCount() + "x)", soundMod.baseColor.getRgb()));
                }
                SoundTracker.SoundPing nearestPing = soundTracker.findNearestPing(playerPos, soundMod);
                if (nearestPing != null) {
                    rows.add(buildRow(playerPos, playerYaw, nearestPing.pos(), nearestPing.blockPos(),
                            nearestPing.category().label + ": " + nearestPing.soundName(),
                            soundMod.getColorForCategory(nearestPing.category())));
                }
            }

            if (!rows.isEmpty()) {
                int maxW = 148;
                for (RadarRow r : rows) {
                    int rowW = 24 + font.width(r.title()) + 8 + font.width(r.meta()) + 10;
                    if (rowW > maxW) maxW = rowW;
                }
                int panelH = 14 + rows.size() * 14 + 4;
                int x = 8;

                if (bgAlpha > 0.02f) {
                    UiDraw.fillRounded(g, x, leftY, maxW, panelH, 5, ColorUtil.withAlpha(theme.bgBase, bgAlpha));
                    UiDraw.outlineRounded(g, x, leftY, maxW, panelH, 5, ColorUtil.withAlpha(theme.border, Math.min(0.8f, bgAlpha)));
                }
                g.text(font, "NEAREST LOCATOR", x + 7, leftY + 4, ColorUtil.withAlpha(theme.textMuted, 0.85f), false);

                int ry = leftY + 15;
                for (RadarRow r : rows) {
                    g.fill(x + 7, ry + 2, x + 10, ry + 8, ColorUtil.withAlpha(r.dotColor(), 1.0f));
                    g.text(font, r.arrow(), x + 13, ry, ColorUtil.withAlpha(ColorUtil.brighten(r.dotColor(), 0.3f), 1.0f), false);
                    g.text(font, r.title(), x + 23, ry, ColorUtil.withAlpha(theme.textPrimary, 1.0f), false);
                    int metaW = font.width(r.meta());
                    g.text(font, r.meta(), x + maxW - metaW - 7, ry, ColorUtil.withAlpha(theme.textMuted, 0.95f), false);
                    ry += 14;
                }
            }
        }

        // Top-right active modules & live counts
        if (hud.showActiveModules.get()) {
            List<Module> active = new ArrayList<>();
            for (Module mod : LuminaClient.getInstance().getModuleManager().getModules()) {
                if (mod.isToggleable() && mod.isEnabled() && mod != hud) {
                    active.add(mod);
                }
            }
            active.sort(Comparator.comparingInt((Module m) -> {
                String line = formatModuleLine(m, hud.showLiveCounts.get());
                return font.width(line);
            }).reversed());

            int screenW = g.guiWidth();
            int y = 8;
            for (Module mod : active) {
                String name = mod.getName();
                String info = hud.showLiveCounts.get() ? mod.getHudInfo() : "";
                int nameW = font.width(name);
                int infoW = info.isEmpty() ? 0 : font.width(info) + 5;
                int pillW = nameW + infoW + 14;
                int pillH = 16;
                int x = screenW - 8 - pillW;

                if (bgAlpha > 0.02f) {
                    UiDraw.fillRounded(g, x, y, pillW, pillH, 4, ColorUtil.withAlpha(theme.bgBase, bgAlpha));
                    UiDraw.outlineRounded(g, x, y, pillW, pillH, 4, ColorUtil.withAlpha(theme.border, Math.min(0.75f, bgAlpha)));
                }
                UiDraw.fillRounded(g, x + pillW - 4, y + 3, 2, pillH - 6, 1, ColorUtil.withAlpha(accent, 1.0f));
                g.text(font, name, x + 6, y + 4, ColorUtil.withAlpha(theme.textPrimary, 1.0f), false);
                if (!info.isEmpty()) {
                    g.text(font, info, x + 6 + nameW + 5, y + 4, ColorUtil.withAlpha(theme.textMuted, 0.95f), false);
                }
                y += pillH + 3;
            }
        }
    }

    private static RadarRow buildRow(Vec3 playerPos, float playerYaw, Vec3 targetCenter, BlockPos pos, String title, int color) {
        double dx = targetCenter.x - playerPos.x;
        double dy = targetCenter.y - playerPos.y;
        double dz = targetCenter.z - playerPos.z;
        int dist = (int) Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));

        // Minecraft yaw: 0 = +Z (South), 90 = -X (West), 180 = -Z (North), -90 = +X (East)
        double targetYaw = Math.toDegrees(Math.atan2(-dx, dz));
        double rel = ((targetYaw - playerYaw) % 360.0 + 540.0) % 360.0 - 180.0;
        int idx = (int) Math.round(rel / 45.0) & 7;
        String arrow = ARROWS[idx];

        String elev = Math.abs(dy) < 3.0 ? "" : (dy > 0 ? " ▲" + Math.round(dy) : " ▼" + Math.round(-dy));
        String meta = dist + "m" + elev + " (" + pos.getX() + ", " + pos.getY() + ", " + pos.getZ() + ")";
        return new RadarRow(arrow, title, meta, color);
    }

    private static String formatModuleLine(Module mod, boolean showCounts) {
        if (!showCounts) return mod.getName();
        String info = mod.getHudInfo();
        return info.isEmpty() ? mod.getName() : mod.getName() + " " + info;
    }
}
