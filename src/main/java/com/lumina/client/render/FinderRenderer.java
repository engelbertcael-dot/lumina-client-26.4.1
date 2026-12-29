package com.lumina.client.render;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.BaseFinderModule;
import com.lumina.client.module.impl.DebrisFinderModule;
import com.lumina.client.module.impl.FreecamModule;
import com.lumina.client.module.impl.SoundFinderModule;
import com.lumina.client.module.impl.SpawnerFinderModule;
import com.lumina.client.module.impl.StorageFinderModule;
import com.lumina.client.util.ColorUtil;
import com.lumina.client.world.BaseDetector;
import com.lumina.client.world.DebrisScanner;
import com.lumina.client.world.FreecamController;
import com.lumina.client.world.SoundTracker;
import com.lumina.client.world.WorldDiscoveryCache;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.CuboidGizmo;
import net.minecraft.gizmos.GizmoPrimitives;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FinderRenderer {
    private static final int MAX_STORAGE_LABELS = 48;
    private static final int MAX_SPAWNER_LABELS = 48;

    private record StorageHighlight(
            AABB box,
            Vec3 center,
            int surfaceY,
            int depth,
            int rgb,
            double distance,
            String label,
            String surfaceTag,
            boolean loaded,
            boolean inStashCluster
    ) {
    }

    private record SpawnerHighlight(
            AABB box,
            Vec3 center,
            int surfaceY,
            int depth,
            int rgb,
            float activationRadius,
            double distance,
            String label,
            String surfaceTag,
            boolean loaded
    ) {
    }

    private record StashHighlight(
            Vec3 center,
            int surfaceY,
            int depth,
            int count,
            double distance,
            int rgb
    ) {
    }

    private record SoundPingHighlight(
            Vec3 pos,
            int rgb,
            double distance,
            float ageFraction,
            String label,
            boolean loud
    ) {
    }

    private record SoundHotspotHighlight(
            Vec3 center,
            int hits,
            double distance,
            int rgb,
            String label
    ) {
    }

    private record BodyMarkerHighlight(
            AABB box,
            Vec3 topCenter,
            int rgb,
            double distance
    ) {
    }

    private record BaseHighlight(
            Vec3 center,
            List<BaseDetector.BaseBlockOutline> storageOutlines,
            int surfaceY,
            int depth,
            int rgb,
            double distance,
            String titleTag,
            String evidenceTag,
            boolean loaded
    ) {
    }

    private record DebrisBoxHighlight(
            AABB box,
            Vec3 center,
            int rgb,
            double distance,
            boolean loaded
    ) {
    }

    private record DebrisVeinHighlight(
            Vec3 center,
            int rgb,
            double distance,
            String label,
            boolean loaded
    ) {
    }

    private static volatile List<StorageHighlight> extractedStorages = List.of();
    private static volatile List<SpawnerHighlight> extractedSpawners = List.of();
    private static volatile List<StashHighlight> extractedStashes = List.of();
    private static volatile List<SoundPingHighlight> extractedSoundPings = List.of();
    private static volatile List<SoundHotspotHighlight> extractedSoundHotspots = List.of();
    private static volatile List<BaseHighlight> extractedBases = List.of();
    private static volatile List<DebrisBoxHighlight> extractedDebrisBoxes = List.of();
    private static volatile List<DebrisVeinHighlight> extractedDebrisVeins = List.of();
    private static volatile BodyMarkerHighlight extractedBodyMarker = null;
    private static volatile Vec3 extractedTracerOrigin = Vec3.ZERO;

    private FinderRenderer() {
    }

    public static void register() {
        LevelExtractionEvents.END_EXTRACTION.register(FinderRenderer::onEndExtraction);
        LevelRenderEvents.BEFORE_GIZMOS.register(FinderRenderer::onBeforeGizmos);
    }

    private static void onEndExtraction(LevelExtractionContext context) {
        Camera camera = context.camera();
        if (context.level() == null || camera == null) {
            extractedStorages = List.of();
            extractedSpawners = List.of();
            extractedStashes = List.of();
            extractedSoundPings = List.of();
            extractedSoundHotspots = List.of();
            extractedBases = List.of();
            extractedDebrisBoxes = List.of();
            extractedDebrisVeins = List.of();
            extractedBodyMarker = null;
            return;
        }

        WorldDiscoveryCache cache = LuminaClient.getInstance().getDiscoveryCache();
        SoundTracker soundTracker = LuminaClient.getInstance().getSoundTracker();
        BaseDetector baseDetector = LuminaClient.getInstance().getBaseDetector();
        DebrisScanner debrisScanner = LuminaClient.getInstance().getDebrisScanner();
        FreecamController freecam = LuminaClient.getInstance().getFreecamController();
        StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
        SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);
        SoundFinderModule soundMod = LuminaClient.getInstance().getModuleManager().get(SoundFinderModule.class);
        BaseFinderModule baseMod = LuminaClient.getInstance().getModuleManager().get(BaseFinderModule.class);
        DebrisFinderModule debrisMod = LuminaClient.getInstance().getModuleManager().get(DebrisFinderModule.class);
        FreecamModule freecamMod = LuminaClient.getInstance().getModuleManager().get(FreecamModule.class);

        boolean showStorage = storageMod != null && storageMod.isEnabled();
        boolean showSpawner = spawnerMod != null && spawnerMod.isEnabled();
        boolean showSound = soundMod != null && soundMod.isEnabled();
        boolean showBases = baseMod != null && baseMod.isEnabled();
        boolean showDebris = debrisMod != null && debrisMod.isEnabled();
        boolean showBody = freecam != null && freecam.isActive() && freecamMod != null && freecamMod.showBodyMarker.get();

        if (!showStorage && !showSpawner && !showSound && !showBases && !showDebris && !showBody) {
            if (storageMod != null) storageMod.setLastFoundCount(0);
            if (spawnerMod != null) spawnerMod.setLastFoundCount(0);
            if (debrisMod != null) debrisMod.setFoundCount(0);
            extractedStorages = List.of();
            extractedSpawners = List.of();
            extractedStashes = List.of();
            extractedSoundPings = List.of();
            extractedSoundHotspots = List.of();
            extractedBases = List.of();
            extractedDebrisBoxes = List.of();
            extractedDebrisVeins = List.of();
            extractedBodyMarker = null;
            return;
        }

        Vec3 camPos = camera.position();
        Vector3fc forward = camera.forwardVector();
        extractedTracerOrigin = camPos.add(forward.x() * 0.45, forward.y() * 0.45, forward.z() * 0.45);

        // Extract storages from persistent cache
        if (showStorage) {
            double maxRange = storageMod.maxRange.get();
            double maxRangeSq = maxRange * maxRange;
            boolean allowUnloaded = storageMod.rememberUnloaded.get();
            boolean mergeDouble = storageMod.mergeDoubleChests.get();
            boolean distScale = storageMod.distanceScaling.get();
            boolean onlyUnderground = storageMod.onlyUnderground.get();
            int minDepth = onlyUnderground ? storageMod.minUndergroundDepth.getInt() : 0;
            boolean useHoriz = storageMod.horizontalRange.get();
            double baseInset = storageMod.boxShrink.get();

            List<WorldDiscoveryCache.StashCluster> rawClusters = storageMod.highlightStashes.get()
                    ? cache.getStashClusters()
                    : List.of();

            List<StorageHighlight> storages = new ArrayList<>();
            Set<BlockPos> mergedDoubleChests = mergeDouble ? new HashSet<>() : null;

            for (List<WorldDiscoveryCache.CachedStorage> chunkList : cache.getAllStorageChunks()) {
                for (WorldDiscoveryCache.CachedStorage entry : chunkList) {
                    if (!storageMod.isKindEnabled(entry.kind())) continue;
                    boolean loaded = cache.isChunkLoaded(entry.chunkKey());
                    if (!loaded && !allowUnloaded) continue;

                    int depth = entry.depthBelowSurface();
                    if (onlyUnderground && depth < minDepth) continue;

                    BlockPos pos = entry.pos();
                    if (mergedDoubleChests != null && entry.kind() == WorldDiscoveryCache.StorageKind.CHEST && mergedDoubleChests.contains(pos)) {
                        continue;
                    }

                    Vec3 center = entry.center();
                    double rangeCheckSq = useHoriz ? horizDistSq(camPos, center) : camPos.distanceToSqr(center);
                    if (rangeCheckSq > maxRangeSq) continue;
                    double dist = Math.sqrt(camPos.distanceToSqr(center));

                    double expand = distScale ? computeDistanceExpansion(dist) : 0.0;
                    AABB box;
                    if (mergedDoubleChests != null
                            && entry.kind() == WorldDiscoveryCache.StorageKind.CHEST
                            && entry.connectedPos() != null
                            && !entry.connectedPos().equals(pos)) {
                        mergedDoubleChests.add(pos);
                        mergedDoubleChests.add(entry.connectedPos());
                        box = createMergedBox(pos, entry.connectedPos(), baseInset, expand);
                    } else {
                        box = createBlockBox(pos, baseInset, expand);
                    }

                    int perTypeRgb = (entry.kind() == WorldDiscoveryCache.StorageKind.SHULKER && storageMod.useShulkerDyeColor.get())
                            ? dyeColorToRgb(entry.shulkerDye())
                            : storageMod.getColorForKind(entry.kind());
                    int rgb = resolveStorageColor(storageMod, perTypeRgb, pos, dist, maxRange);

                    boolean inStash = false;
                    for (WorldDiscoveryCache.StashCluster c : rawClusters) {
                        if (c.center().distanceToSqr(center) <= 22.0 * 22.0) {
                            inStash = true;
                            break;
                        }
                    }

                    String suffix = loaded ? "" : "*";
                    String tag = entry.kind().label + " " + Math.round(dist) + "m" + suffix;
                    String surfaceTag = "▼ " + entry.kind().label + " (" + depth + "m deep) • " + Math.round(dist) + "m" + suffix;
                    storages.add(new StorageHighlight(box, center, entry.surfaceY(), depth, rgb, dist, tag, surfaceTag, loaded, inStash));
                }
            }

            storages.sort(Comparator.comparingDouble(StorageHighlight::distance));
            storageMod.setLastFoundCount(storages.size());
            extractedStorages = storages;

            // Extract Stash Clusters
            if (storageMod.highlightStashes.get()) {
                List<StashHighlight> stashes = new ArrayList<>();
                int stashRgb = storageMod.stashColor.getRgb();
                for (WorldDiscoveryCache.StashCluster cluster : rawClusters) {
                    int depth = cluster.depthBelowSurface();
                    if (onlyUnderground && depth < minDepth) continue;
                    double rangeCheckSq = useHoriz ? horizDistSq(camPos, cluster.center()) : camPos.distanceToSqr(cluster.center());
                    if (rangeCheckSq > maxRangeSq) continue;
                    double dist = Math.sqrt(camPos.distanceToSqr(cluster.center()));
                    stashes.add(new StashHighlight(cluster.center(), cluster.surfaceY(), depth, cluster.count(), dist, stashRgb));
                }
                extractedStashes = stashes;
            } else {
                extractedStashes = List.of();
            }
        } else {
            if (storageMod != null) storageMod.setLastFoundCount(0);
            extractedStorages = List.of();
            extractedStashes = List.of();
        }

        // Extract spawners from persistent cache
        if (showSpawner) {
            double maxRange = spawnerMod.maxRange.get();
            double maxRangeSq = maxRange * maxRange;
            boolean allowUnloaded = spawnerMod.rememberUnloaded.get();
            boolean distScale = spawnerMod.distanceScaling.get();
            boolean useHoriz = spawnerMod.horizontalRange.get();
            double baseInset = spawnerMod.boxShrink.get();

            List<SpawnerHighlight> spawners = new ArrayList<>();
            for (List<WorldDiscoveryCache.CachedSpawner> chunkList : cache.getAllSpawnerChunks()) {
                for (WorldDiscoveryCache.CachedSpawner entry : chunkList) {
                    if (entry.trial() && !spawnerMod.trialSpawners.get()) continue;
                    if (!entry.trial() && !spawnerMod.mobSpawners.get()) continue;

                    boolean loaded = cache.isChunkLoaded(entry.chunkKey());
                    if (!loaded && !allowUnloaded) continue;

                    Vec3 center = entry.center();
                    double rangeCheckSq = useHoriz ? horizDistSq(camPos, center) : camPos.distanceToSqr(center);
                    if (rangeCheckSq > maxRangeSq) continue;
                    double dist = Math.sqrt(camPos.distanceToSqr(center));

                    double expand = distScale ? computeDistanceExpansion(dist) : 0.0;
                    AABB box = createBlockBox(entry.pos(), baseInset, expand);

                    int baseRgb = entry.trial() ? spawnerMod.trialSpawnerColor.getRgb() : spawnerMod.spawnerColor.getRgb();
                    if (spawnerMod.colorMode.get() == SpawnerFinderModule.ColorMode.MOB_TYPE) {
                        baseRgb = mobKeyColor(entry.mobKey(), baseRgb);
                    }
                    int rgb = resolveSpawnerColor(spawnerMod, baseRgb, entry.pos(), dist, maxRange);

                    int depth = entry.depthBelowSurface();
                    String suffix = loaded ? "" : "*";
                    String tag = entry.mobLabel() + " " + Math.round(dist) + "m" + suffix;
                    String surfaceTag = "▼ " + entry.mobLabel() + " (" + depth + "m deep) • " + Math.round(dist) + "m" + suffix;
                    spawners.add(new SpawnerHighlight(box, center, entry.surfaceY(), depth, rgb, entry.activationRadius(), dist, tag, surfaceTag, loaded));
                }
            }

            spawners.sort(Comparator.comparingDouble(SpawnerHighlight::distance));
            spawnerMod.setLastFoundCount(spawners.size());
            extractedSpawners = spawners;
        } else {
            if (spawnerMod != null) spawnerMod.setLastFoundCount(0);
            extractedSpawners = List.of();
        }

        // Extract SoundFinder pings & base hotspots
        if (showSound && soundTracker != null) {
            double maxRange = soundMod.maxRange.get();
            double maxRangeSq = maxRange * maxRange;
            long now = System.currentTimeMillis();
            double maxAgeMs = Math.max(1000.0, soundMod.pingDuration.getInt() * 1000.0);

            List<SoundPingHighlight> pings = new ArrayList<>();
            for (SoundTracker.SoundPing p : soundTracker.getActivePings()) {
                if (!soundMod.isCategoryEnabled(p.category())) continue;
                double distSq = camPos.distanceToSqr(p.pos());
                if (distSq > maxRangeSq) continue;
                double dist = Math.sqrt(distSq);
                float ageFrac = (float) Math.clamp((now - p.timestampMs()) / maxAgeMs, 0.0, 1.0);
                int baseRgb = soundMod.getColorForCategory(p.category());
                int rgb = resolveSoundColor(soundMod, baseRgb, p.blockPos(), dist, maxRange);
                String tag = p.category().label + ": " + p.soundName() + " " + Math.round(dist) + "m";
                boolean loud = p.category() == SoundFinderModule.SoundCategory.GLOBAL;
                pings.add(new SoundPingHighlight(p.pos(), rgb, dist, ageFrac, tag, loud));
            }
            extractedSoundPings = pings;

            if (soundMod.rememberBaseHotspots.get()) {
                List<SoundHotspotHighlight> hotspots = new ArrayList<>();
                int minHits = soundMod.baseHotspotThreshold.getInt();
                for (SoundTracker.BaseHotspot h : soundTracker.getConfirmedHotspots(minHits)) {
                    double distSq = camPos.distanceToSqr(h.center());
                    if (distSq > maxRangeSq) continue;
                    double dist = Math.sqrt(distSq);
                    int rgb = resolveSoundColor(soundMod, soundMod.baseColor.getRgb(), h.anchor(), dist, maxRange);
                    String tag = "SOUND BASE (" + h.hitCount() + "x) • " + Math.round(dist) + "m";
                    hotspots.add(new SoundHotspotHighlight(h.center(), h.hitCount(), dist, rgb, tag));
                }
                extractedSoundHotspots = hotspots;
            } else {
                extractedSoundHotspots = List.of();
            }
        } else {
            extractedSoundPings = List.of();
            extractedSoundHotspots = List.of();
        }

        // Extract BaseFinder suspected underground bases
        if (showBases && baseDetector != null) {
            double maxRange = baseMod.maxRange.get();
            double maxRangeSq = maxRange * maxRange;
            boolean useHoriz = baseMod.horizontalRange.get();

            List<BaseHighlight> bases = new ArrayList<>();
            for (BaseDetector.SuspectedBase b : baseDetector.getSuspectedBases()) {
                double rangeCheckSq = useHoriz ? horizDistSq(camPos, b.center()) : camPos.distanceToSqr(b.center());
                if (rangeCheckSq > maxRangeSq) continue;
                double dist = Math.sqrt(camPos.distanceToSqr(b.center()));

                int baseRgb = baseMod.getColorForBase(b.tier(), b.status());
                int rgb = resolveBaseColor(baseMod, baseRgb, b.anchor(), dist, maxRange);
                String suffix = b.loaded() ? "" : "*";
                String titleTag = (b.status() == BaseFinderModule.BaseStatus.NATURAL_HINT)
                        ? ("▼ NATURAL CLUE [" + b.depth() + "m deep] • " + Math.round(dist) + "m" + suffix)
                        : ("▼ " + b.tier().label.toUpperCase() + " BASE [" + b.status().badge + "] • " + b.depth() + "m deep • " + Math.round(dist) + "m" + suffix);
                String evidenceTag = (b.statusReason() != null && !b.statusReason().isEmpty())
                        ? (b.statusReason() + " | " + b.evidenceSummary())
                        : b.evidenceSummary();
                bases.add(new BaseHighlight(b.center(), b.storageOutlines(), b.surfaceY(), b.depth(), rgb, dist, titleTag, evidenceTag, b.loaded()));
            }
            extractedBases = bases;
        } else {
            extractedBases = List.of();
        }

        // Extract DebrisFinder Ancient Debris blocks & veins
        if (showDebris && debrisScanner != null) {
            double maxRange = debrisMod.maxRange.get();
            double maxRangeSq = maxRange * maxRange;
            int minY = debrisMod.minY.getInt();
            int maxY = debrisMod.maxY.getInt();
            boolean allowUnloaded = debrisMod.rememberUnloaded.get();
            double inset = debrisMod.boxShrink.get();

            List<DebrisBoxHighlight> boxes = new ArrayList<>();
            for (List<DebrisScanner.DebrisBlock> chunkList : debrisScanner.getAllDebrisChunks()) {
                for (DebrisScanner.DebrisBlock entry : chunkList) {
                    boolean loaded = debrisScanner.isChunkLoaded(entry.chunkKey());
                    if (!loaded && !allowUnloaded) continue;
                    int y = entry.pos().getY();
                    if (y < minY || y > maxY) continue;

                    Vec3 center = entry.center();
                    double distSq = camPos.distanceToSqr(center);
                    if (distSq > maxRangeSq) continue;
                    double dist = Math.sqrt(distSq);

                    int rgb = resolveDebrisColor(debrisMod, entry.pos(), dist, maxRange);
                    boxes.add(new DebrisBoxHighlight(createBlockBox(entry.pos(), inset, 0.0), center, rgb, dist, loaded));
                }
            }
            debrisMod.setFoundCount(boxes.size());
            extractedDebrisBoxes = boxes;

            List<DebrisVeinHighlight> veins = new ArrayList<>();
            for (DebrisScanner.DebrisVein v : debrisScanner.getVeins()) {
                if (!v.loaded() && !allowUnloaded) continue;
                double distSq = camPos.distanceToSqr(v.center());
                if (distSq > maxRangeSq) continue;
                double dist = Math.sqrt(distSq);
                int rgb = resolveDebrisColor(debrisMod, v.anchor(), dist, maxRange);
                String tag = "Debris" + (v.size() > 1 ? " x" + v.size() : "") + " (Y:" + v.anchor().getY() + ") • " + Math.round(dist) + "m" + (v.loaded() ? "" : "*");
                veins.add(new DebrisVeinHighlight(v.center(), rgb, dist, tag, v.loaded()));
            }
            veins.sort(Comparator.comparingDouble(DebrisVeinHighlight::distance));
            extractedDebrisVeins = veins;
        } else {
            if (debrisMod != null) debrisMod.setFoundCount(0);
            extractedDebrisBoxes = List.of();
            extractedDebrisVeins = List.of();
        }

        // Extract Freecam parked-body return marker
        if (showBody) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                AABB playerBox = mc.player.getBoundingBox();
                Vec3 top = new Vec3((playerBox.minX + playerBox.maxX) * 0.5, playerBox.maxY + 0.45, (playerBox.minZ + playerBox.maxZ) * 0.5);
                double dist = camPos.distanceTo(mc.player.getEyePosition());
                extractedBodyMarker = new BodyMarkerHighlight(playerBox, top, freecamMod.bodyMarkerColor.getRgb(), dist);
            } else {
                extractedBodyMarker = null;
            }
        } else {
            extractedBodyMarker = null;
        }
    }

    private static void onBeforeGizmos(LevelSubmitContext context) {
        StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
        SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);
        SoundFinderModule soundMod = LuminaClient.getInstance().getModuleManager().get(SoundFinderModule.class);
        BaseFinderModule baseMod = LuminaClient.getInstance().getModuleManager().get(BaseFinderModule.class);
        DebrisFinderModule debrisMod = LuminaClient.getInstance().getModuleManager().get(DebrisFinderModule.class);

        List<StorageHighlight> storages = extractedStorages;
        List<SpawnerHighlight> spawners = extractedSpawners;
        List<StashHighlight> stashes = extractedStashes;
        List<SoundPingHighlight> soundPings = extractedSoundPings;
        List<SoundHotspotHighlight> soundHotspots = extractedSoundHotspots;
        List<BaseHighlight> bases = extractedBases;
        List<DebrisBoxHighlight> debrisBoxes = extractedDebrisBoxes;
        List<DebrisVeinHighlight> debrisVeins = extractedDebrisVeins;
        BodyMarkerHighlight bodyMarker = extractedBodyMarker;

        if (((storages.isEmpty() && stashes.isEmpty()) || storageMod == null || !storageMod.isEnabled())
                && (spawners.isEmpty() || spawnerMod == null || !spawnerMod.isEnabled())
                && ((soundPings.isEmpty() && soundHotspots.isEmpty()) || soundMod == null || !soundMod.isEnabled())
                && (bases.isEmpty() || baseMod == null || !baseMod.isEnabled())
                && (debrisBoxes.isEmpty() || debrisMod == null || !debrisMod.isEnabled())
                && bodyMarker == null) {
            return;
        }

        DrawableGizmoPrimitives standardPrimitives = new DrawableGizmoPrimitives();
        DrawableGizmoPrimitives alwaysOnTopPrimitives = new DrawableGizmoPrimitives();
        Vec3 tracerOrigin = extractedTracerOrigin;

        // Render StorageFinder
        if (storageMod != null && storageMod.isEnabled()) {
            DrawableGizmoPrimitives target = storageMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            StorageFinderModule.RenderMode mode = storageMod.renderMode.get();

            float baseOutlineAlpha = storageMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = storageMod.fillOpacity.getFloat() / 100.0f;
            float baseWidth = storageMod.lineWidth.getFloat();
            boolean distScale = storageMod.distanceScaling.get();
            boolean surfaceLocator = storageMod.surfaceLocator.get();
            boolean surfaceBeams = surfaceLocator && storageMod.surfaceBeams.get();
            boolean surfaceRings = surfaceLocator && storageMod.surfaceRings.get();
            boolean surfaceTags = surfaceLocator && storageMod.surfaceDepthTags.get();
            double surfaceBeamH = storageMod.surfaceBeamHeight.get();
            boolean drawBeams = storageMod.skyBeams.get() || mode == StorageFinderModule.RenderMode.BEACON;
            double beamH = storageMod.beamHeight.get();
            boolean drawLabels = storageMod.showLabels.get();
            double labelMinDist = storageMod.labelMinDistance.get();
            boolean drawTracers = storageMod.tracers.get();
            float tracerAlpha = storageMod.tracerOpacity.getFloat() / 100.0f;

            float pulseMul = (mode == StorageFinderModule.RenderMode.PULSE)
                    ? ColorUtil.pulseFactor(storageMod.pulseSpeed.get())
                    : 1.0f;

            int labelsDrawn = 0;
            int surfaceTagsDrawn = 0;
            for (StorageHighlight item : storages) {
                float cacheMul = item.loaded() ? 1.0f : 0.78f;
                float strokeW = distScale ? Math.min(6.0f, baseWidth + (float) (item.distance() / 180.0)) : baseWidth;
                int outlineArgb = ColorUtil.withAlpha(item.rgb(), baseOutlineAlpha * pulseMul * cacheMul);
                int fillArgb = ColorUtil.withAlpha(item.rgb(), baseFillAlpha * pulseMul * cacheMul);

                switch (mode) {
                    case BOTH, PULSE, BEACON -> emitBox(target, item.box(), outlineArgb, fillArgb, strokeW, true, true);
                    case OUTLINE -> emitBox(target, item.box(), outlineArgb, 0, strokeW, true, false);
                    case FILL -> emitBox(target, item.box(), 0, fillArgb, strokeW, false, true);
                    case CORNERS -> {
                        if (baseFillAlpha > 0.01f) {
                            emitBox(target, item.box(), 0, fillArgb, strokeW, false, true);
                        }
                        if (baseOutlineAlpha > 0.01f) {
                            emitCorners(target, item.box(), outlineArgb, strokeW);
                        }
                    }
                    case FLAT -> emitFlatPlates(target, item.box(), outlineArgb, fillArgb, strokeW);
                }

                boolean isBuried = item.depth() >= 4;
                boolean projectToSurface = surfaceLocator && isBuried && !item.inStashCluster();

                if (drawBeams || (projectToSurface && surfaceBeams)) {
                    double targetTopY = Math.max(
                            item.box().maxY + beamH,
                            projectToSurface ? (item.surfaceY() + surfaceBeamH) : (item.box().maxY + beamH)
                    );
                    double effectiveHeight = Math.max(8.0, targetTopY - item.box().maxY);
                    emitBeaconColumn(target, item.box(), item.rgb(), baseOutlineAlpha * cacheMul, baseFillAlpha * cacheMul, strokeW, effectiveHeight, 0.18);
                }

                if (projectToSurface && surfaceRings) {
                    Vec3 surfacePos = new Vec3(item.center().x, item.surfaceY() + 0.12, item.center().z);
                    float ringRadius = (float) (0.85 + Math.min(2.0, item.distance() * 0.012));
                    int ringArgb = ColorUtil.withAlpha(item.rgb(), Math.max(0.75f, baseOutlineAlpha * cacheMul));
                    new CircleGizmo(surfacePos, ringRadius, CircleGizmo.Plane.XZ, GizmoStyle.stroke(ringArgb, Math.max(2.0f, strokeW))).emit(target, 1.0f);
                }

                if (projectToSurface && surfaceTags && surfaceTagsDrawn < MAX_STORAGE_LABELS) {
                    float textScale = computeTextScale(item.distance());
                    int textColor = ColorUtil.withAlpha(ColorUtil.brighten(item.rgb(), 0.42f), 1.0f);
                    Vec3 surfaceLabelPos = new Vec3(item.center().x, item.surfaceY() + 1.4 + Math.min(4.0, item.distance() * 0.016), item.center().z);
                    target.addText(surfaceLabelPos, item.surfaceTag(), TextGizmo.Style.forColorAndCentered(textColor).withScale(textScale));
                    surfaceTagsDrawn++;
                }

                if (drawLabels && labelsDrawn < MAX_STORAGE_LABELS && item.distance() >= labelMinDist) {
                    float textScale = computeTextScale(item.distance());
                    int textColor = ColorUtil.withAlpha(ColorUtil.brighten(item.rgb(), 0.35f), Math.max(0.75f, baseOutlineAlpha));
                    Vec3 textPos = new Vec3(item.center().x, item.box().maxY + 0.55 + Math.min(2.5, item.distance() * 0.012), item.center().z);
                    target.addText(textPos, item.label(), TextGizmo.Style.forColorAndCentered(textColor).withScale(textScale));
                    labelsDrawn++;
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(item.rgb(), tracerAlpha * cacheMul);
                    target.addLine(tracerOrigin, item.center(), tracerArgb, Math.max(1.0f, strokeW * 0.7f));
                }
            }

            // Render Stash Cluster Beacons, Surface Dig Rings & Labels
            if (storageMod.highlightStashes.get() && !stashes.isEmpty()) {
                for (StashHighlight stash : stashes) {
                    double half = 0.55 + Math.min(1.5, stash.distance() * 0.008);
                    AABB anchorBox = new AABB(
                            stash.center().x - half, stash.center().y - 0.5, stash.center().z - half,
                            stash.center().x + half, stash.center().y + 0.5, stash.center().z + half
                    );
                    double topY = Math.max(
                            anchorBox.maxY + beamH + 24.0,
                            stash.surfaceY() + surfaceBeamH + 24.0
                    );
                    double effectiveH = Math.max(16.0, topY - anchorBox.maxY);
                    emitBeaconColumn(target, anchorBox, stash.rgb(), Math.max(0.75f, baseOutlineAlpha), Math.max(0.24f, baseFillAlpha), Math.max(2.4f, baseWidth), effectiveH, 0.32);

                    boolean stashBuried = stash.depth() >= 4;
                    if (surfaceLocator && surfaceRings && stashBuried) {
                        Vec3 surfPos = new Vec3(stash.center().x, stash.surfaceY() + 0.15, stash.center().z);
                        float ringR = (float) (2.2 + Math.min(3.5, stash.distance() * 0.015));
                        int ringArgb = ColorUtil.withAlpha(stash.rgb(), 0.95f);
                        new CircleGizmo(surfPos, ringR, CircleGizmo.Plane.XZ, GizmoStyle.stroke(ringArgb, Math.max(2.5f, baseWidth))).emit(target, 1.0f);
                    }

                    String stashLabel = stashBuried
                            ? ("▼ STASH (" + stash.count() + ") • " + stash.depth() + "m deep • " + Math.round(stash.distance()) + "m")
                            : ("STASH (" + stash.count() + ") • " + Math.round(stash.distance()) + "m");
                    float scale = computeTextScale(stash.distance()) * 1.18f;
                    int labelArgb = ColorUtil.withAlpha(ColorUtil.brighten(stash.rgb(), 0.42f), 1.0f);
                    double labelY = stashBuried && surfaceLocator
                            ? (stash.surfaceY() + 2.4 + Math.min(6.0, stash.distance() * 0.02))
                            : (stash.center().y + 2.4 + Math.min(6.0, stash.distance() * 0.02));
                    Vec3 labelPos = new Vec3(stash.center().x, labelY, stash.center().z);
                    target.addText(labelPos, stashLabel, TextGizmo.Style.forColorAndCentered(labelArgb).withScale(scale));
                }
            }
        }

        // Render SpawnerFinder
        if (spawnerMod != null && spawnerMod.isEnabled() && !spawners.isEmpty()) {
            DrawableGizmoPrimitives target = spawnerMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            SpawnerFinderModule.RenderMode mode = spawnerMod.renderMode.get();

            float baseOutlineAlpha = spawnerMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = spawnerMod.fillOpacity.getFloat() / 100.0f;
            float baseWidth = spawnerMod.lineWidth.getFloat();
            boolean distScale = spawnerMod.distanceScaling.get();
            boolean surfaceLocator = spawnerMod.surfaceLocator.get();
            boolean surfaceRings = surfaceLocator && spawnerMod.surfaceRings.get();
            boolean drawBeams = spawnerMod.skyBeams.get() || mode == SpawnerFinderModule.RenderMode.BEACON;
            double beamH = spawnerMod.beamHeight.get();
            boolean drawLabels = spawnerMod.showLabels.get();
            boolean drawRing = spawnerMod.activationRangeRing.get();
            boolean drawTracers = spawnerMod.tracers.get();
            float tracerAlpha = spawnerMod.tracerOpacity.getFloat() / 100.0f;

            float pulseMul = (mode == SpawnerFinderModule.RenderMode.PULSE)
                    ? ColorUtil.pulseFactor(spawnerMod.pulseSpeed.get())
                    : 1.0f;

            int labelsDrawn = 0;
            for (SpawnerHighlight item : spawners) {
                float cacheMul = item.loaded() ? 1.0f : 0.80f;
                float strokeW = distScale ? Math.min(6.5f, baseWidth + (float) (item.distance() / 160.0)) : baseWidth;
                int outlineArgb = ColorUtil.withAlpha(item.rgb(), baseOutlineAlpha * pulseMul * cacheMul);
                int fillArgb = ColorUtil.withAlpha(item.rgb(), baseFillAlpha * pulseMul * cacheMul);

                switch (mode) {
                    case BOTH, PULSE, BEACON -> emitBox(target, item.box(), outlineArgb, fillArgb, strokeW, true, true);
                    case OUTLINE -> emitBox(target, item.box(), outlineArgb, 0, strokeW, true, false);
                    case FILL -> emitBox(target, item.box(), 0, fillArgb, strokeW, false, true);
                    case CORNERS -> {
                        if (baseFillAlpha > 0.01f) {
                            emitBox(target, item.box(), 0, fillArgb, strokeW, false, true);
                        }
                        if (baseOutlineAlpha > 0.01f) {
                            emitCorners(target, item.box(), outlineArgb, strokeW);
                        }
                    }
                }

                boolean isBuried = item.depth() >= 4;

                if (drawBeams || (surfaceLocator && isBuried)) {
                    double targetTopY = Math.max(
                            item.box().maxY + beamH,
                            surfaceLocator ? (item.surfaceY() + Math.max(48.0, beamH * 0.65)) : (item.box().maxY + beamH)
                    );
                    double effectiveH = Math.max(12.0, targetTopY - item.box().maxY);
                    emitBeaconColumn(target, item.box(), item.rgb(), baseOutlineAlpha * cacheMul, baseFillAlpha * cacheMul, strokeW, effectiveH, 0.24);
                }

                if (surfaceRings && isBuried) {
                    Vec3 surfPos = new Vec3(item.center().x, item.surfaceY() + 0.14, item.center().z);
                    float ringR = (float) (1.2 + Math.min(2.4, item.distance() * 0.013));
                    int ringArgb = ColorUtil.withAlpha(item.rgb(), Math.max(0.8f, baseOutlineAlpha * cacheMul));
                    new CircleGizmo(surfPos, ringR, CircleGizmo.Plane.XZ, GizmoStyle.stroke(ringArgb, Math.max(2.2f, strokeW))).emit(target, 1.0f);
                }

                if (drawLabels && labelsDrawn < MAX_SPAWNER_LABELS) {
                    float scale = computeTextScale(item.distance()) * 1.1f;
                    int labelArgb = ColorUtil.withAlpha(ColorUtil.brighten(item.rgb(), 0.42f), 1.0f);
                    Vec3 labelPos = new Vec3(item.center().x, item.box().maxY + 0.75 + Math.min(3.5, item.distance() * 0.015), item.center().z);
                    target.addText(labelPos, item.label(), TextGizmo.Style.forColorAndCentered(labelArgb).withScale(scale));
                    if (surfaceLocator && isBuried) {
                        Vec3 surfLabelPos = new Vec3(item.center().x, item.surfaceY() + 1.8 + Math.min(4.5, item.distance() * 0.016), item.center().z);
                        target.addText(surfLabelPos, item.surfaceTag(), TextGizmo.Style.forColorAndCentered(labelArgb).withScale(scale));
                    }
                    labelsDrawn++;
                }

                if (drawRing && baseOutlineAlpha > 0.01f) {
                    int ringColor = ColorUtil.withAlpha(item.rgb(), Math.min(1.0f, baseOutlineAlpha * 0.72f));
                    new CircleGizmo(item.center(), item.activationRadius(), CircleGizmo.Plane.XZ,
                            GizmoStyle.stroke(ringColor, Math.max(1.25f, strokeW * 0.8f)))
                            .emit(target, 1.0f);
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(item.rgb(), tracerAlpha * cacheMul);
                    target.addLine(tracerOrigin, item.center(), tracerArgb, Math.max(1.0f, strokeW * 0.8f));
                }
            }
        }

        // Render SoundFinder pings & detected base hotspots
        if (soundMod != null && soundMod.isEnabled()) {
            DrawableGizmoPrimitives target = soundMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            SoundFinderModule.RenderMode mode = soundMod.renderMode.get();

            float baseOutlineAlpha = soundMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = soundMod.fillOpacity.getFloat() / 100.0f;
            float baseWidth = soundMod.lineWidth.getFloat();
            boolean drawBeams = soundMod.skyBeams.get() || mode == SoundFinderModule.RenderMode.BEACON;
            double beamH = soundMod.beamHeight.get();
            boolean drawLabels = soundMod.showLabels.get();
            boolean drawTracers = soundMod.tracers.get();
            float tracerAlpha = soundMod.tracerOpacity.getFloat() / 100.0f;

            float pulseMul = (mode == SoundFinderModule.RenderMode.PULSE) ? ColorUtil.pulseFactor(1.6) : 1.0f;
            double seconds = System.currentTimeMillis() / 1000.0;

            for (SoundPingHighlight ping : soundPings) {
                // Smooth fade out during the last 35% of ping lifetime
                float fade = ping.ageFraction() < 0.65f ? 1.0f : Math.clamp(1.0f - (ping.ageFraction() - 0.65f) / 0.35f, 0.0f, 1.0f);
                float strokeW = Math.min(6.0f, baseWidth + (float) (ping.distance() / 180.0));
                int outlineArgb = ColorUtil.withAlpha(ping.rgb(), baseOutlineAlpha * fade * pulseMul);
                int fillArgb = ColorUtil.withAlpha(ping.rgb(), baseFillAlpha * fade * pulseMul);

                double half = 0.32 + Math.min(1.0, ping.distance() * 0.005);
                AABB markerBox = new AABB(
                        ping.pos().x - half, ping.pos().y - half, ping.pos().z - half,
                        ping.pos().x + half, ping.pos().y + half, ping.pos().z + half
                );

                // Expanding sonar wave ring for SONAR, BOTH, PULSE
                if (mode == SoundFinderModule.RenderMode.SONAR || mode == SoundFinderModule.RenderMode.BOTH || mode == SoundFinderModule.RenderMode.PULSE) {
                    float wavePhase = (float) ((seconds * 0.85 + (ping.pos().x * 0.13)) % 1.0);
                    float radius = 0.6f + wavePhase * (float) (2.8 + Math.min(4.0, ping.distance() * 0.018));
                    int ringArgb = ColorUtil.withAlpha(ping.rgb(), baseOutlineAlpha * fade * (1.0f - wavePhase * 0.72f));
                    new CircleGizmo(ping.pos(), radius, CircleGizmo.Plane.XZ, GizmoStyle.stroke(ringArgb, strokeW)).emit(target, 1.0f);
                }

                if (mode == SoundFinderModule.RenderMode.BOX || mode == SoundFinderModule.RenderMode.BOTH
                        || mode == SoundFinderModule.RenderMode.BEACON || mode == SoundFinderModule.RenderMode.PULSE
                        || mode == SoundFinderModule.RenderMode.SONAR) {
                    emitBox(target, markerBox, outlineArgb, fillArgb, strokeW, true, mode != SoundFinderModule.RenderMode.SONAR || baseFillAlpha > 0.01f);
                }

                if ((mode == SoundFinderModule.RenderMode.BEACON) || (drawBeams && ping.loud())) {
                    emitBeaconColumn(target, markerBox, ping.rgb(), baseOutlineAlpha * fade, baseFillAlpha * fade, strokeW, beamH, 0.22);
                }

                if (drawLabels && fade > 0.08f) {
                    float scale = computeTextScale(ping.distance()) * 1.05f;
                    int labelArgb = ColorUtil.withAlpha(ColorUtil.brighten(ping.rgb(), 0.38f), Math.max(0.25f, fade));
                    Vec3 labelPos = new Vec3(ping.pos().x, markerBox.maxY + 0.65 + Math.min(3.0, ping.distance() * 0.014), ping.pos().z);
                    target.addText(labelPos, ping.label(), TextGizmo.Style.forColorAndCentered(labelArgb).withScale(scale));
                }

                if (drawTracers && tracerAlpha > 0.01f && fade > 0.05f) {
                    int tracerArgb = ColorUtil.withAlpha(ping.rgb(), tracerAlpha * fade);
                    target.addLine(tracerOrigin, ping.pos(), tracerArgb, Math.max(1.0f, strokeW * 0.75f));
                }
            }

            // Render Confirmed Persistent Base Sound Hotspots
            for (SoundHotspotHighlight hotspot : soundHotspots) {
                float strokeW = Math.min(6.0f, baseWidth + (float) (hotspot.distance() / 160.0));
                double half = 0.6 + Math.min(1.4, hotspot.distance() * 0.007);
                AABB anchorBox = new AABB(
                        hotspot.center().x - half, hotspot.center().y - 0.5, hotspot.center().z - half,
                        hotspot.center().x + half, hotspot.center().y + 0.5, hotspot.center().z + half
                );

                int ringArgb = ColorUtil.withAlpha(hotspot.rgb(), Math.max(0.65f, baseOutlineAlpha));
                new CircleGizmo(hotspot.center(), 3.2f, CircleGizmo.Plane.XZ, GizmoStyle.stroke(ringArgb, strokeW)).emit(target, 1.0f);

                if (drawBeams) {
                    emitBeaconColumn(target, anchorBox, hotspot.rgb(), Math.max(0.75f, baseOutlineAlpha), Math.max(0.22f, baseFillAlpha), strokeW, beamH + 16.0, 0.30);
                }

                if (drawLabels) {
                    float scale = computeTextScale(hotspot.distance()) * 1.15f;
                    int labelArgb = ColorUtil.withAlpha(ColorUtil.brighten(hotspot.rgb(), 0.4f), 1.0f);
                    Vec3 labelPos = new Vec3(hotspot.center().x, hotspot.center().y + 2.2 + Math.min(5.0, hotspot.distance() * 0.018), hotspot.center().z);
                    target.addText(labelPos, hotspot.label(), TextGizmo.Style.forColorAndCentered(labelArgb).withScale(scale));
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(hotspot.rgb(), tracerAlpha);
                    target.addLine(tracerOrigin, hotspot.center(), tracerArgb, Math.max(1.0f, strokeW * 0.8f));
                }
            }
        }

        // Render BaseFinder above-ground markers, sky beams, concentric bullseye rings & individual storage outlines
        if (baseMod != null && baseMod.isEnabled() && !bases.isEmpty()) {
            DrawableGizmoPrimitives target = baseMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            BaseFinderModule.RenderMode mode = baseMod.renderMode.get();

            float baseOutlineAlpha = baseMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = baseMod.fillOpacity.getFloat() / 100.0f;
            float baseWidth = baseMod.lineWidth.getFloat();
            boolean drawBeams = baseMod.surfaceBeams.get() || mode == BaseFinderModule.RenderMode.BEACON || mode == BaseFinderModule.RenderMode.BOTH;
            double aboveSurfH = baseMod.aboveSurfaceBeamHeight.get();
            boolean drawRings = baseMod.surfaceRings.get() || mode == BaseFinderModule.RenderMode.RINGS || mode == BaseFinderModule.RenderMode.BOTH;
            boolean drawTags = baseMod.showEvidenceTags.get();
            boolean outlineStorage = baseMod.outlineBaseStorage.get();
            boolean colorByType = baseMod.colorStorageByType.get();
            boolean useHorizonProj = baseMod.horizonProjection.get();
            boolean drawTracers = baseMod.tracers.get();
            float tracerAlpha = baseMod.tracerOpacity.getFloat() / 100.0f;

            Minecraft mc = Minecraft.getInstance();
            int renderDistChunks = (mc != null && mc.options != null) ? mc.options.renderDistance().get() : 12;
            double safeHorizon = Math.min(440.0, Math.max(160.0, renderDistChunks * 16.0 * 2.4));
            Vec3 camPos = context.levelState().cameraRenderState != null && context.levelState().cameraRenderState.pos != null
                    ? context.levelState().cameraRenderState.pos
                    : tracerOrigin;

            float pulseMul = (mode == BaseFinderModule.RenderMode.PULSE) ? ColorUtil.pulseFactor(1.4) : 1.0f;

            for (BaseHighlight base : bases) {
                float cacheMul = base.loaded() ? 1.0f : 0.85f;
                double realDist = base.distance();
                boolean projected = useHorizonProj && realDist > safeHorizon;

                // For ultra-far bases beyond GPU far clip plane, project beacon & tag cleanly onto the horizon!
                Vec3 drawCenter = base.center();
                double drawSurfaceY = base.surfaceY();
                double drawDist = realDist;
                if (projected) {
                    Vec3 dir = base.center().subtract(camPos);
                    double len = Math.max(1.0, dir.length());
                    Vec3 horizDir = new Vec3(dir.x / len, 0.0, dir.z / len);
                    double hLen = Math.max(0.001, horizDir.length());
                    drawCenter = new Vec3(
                            camPos.x + (horizDir.x / hLen) * safeHorizon,
                            Math.clamp(base.center().y, camPos.y - 80.0, camPos.y + 40.0),
                            camPos.z + (horizDir.z / hLen) * safeHorizon
                    );
                    drawSurfaceY = Math.max(camPos.y - 24.0, Math.min(camPos.y + 18.0, base.surfaceY()));
                    drawDist = safeHorizon;
                }

                float strokeW = Math.min(7.0f, baseWidth + (float) (drawDist / 140.0));

                // 1. Individual outlines around every Chest, Shulker, Dropper, Barrel, Furnace & Workstation inside the base (replaces giant square box!)
                if (outlineStorage && !projected && base.storageOutlines() != null && !base.storageOutlines().isEmpty()) {
                    double expand = computeDistanceExpansion(realDist) * 0.55;
                    for (BaseDetector.BaseBlockOutline block : base.storageOutlines()) {
                        int blockRgb = colorByType ? block.kind().defaultRgb : base.rgb();
                        int bOutlineArgb = ColorUtil.withAlpha(blockRgb, baseOutlineAlpha * pulseMul * cacheMul);
                        int bFillArgb = ColorUtil.withAlpha(blockRgb, baseFillAlpha * pulseMul * cacheMul);
                        AABB box = expand > 0.0 ? block.box().inflate(expand) : block.box();
                        emitBox(target, box, bOutlineArgb, bFillArgb, strokeW, true, true);
                    }
                }

                // 2. Full sky-piercing vertical beam (scales width subtly with distance so it stays visible thousands of blocks away!)
                if (drawBeams) {
                    double beamHalf = Math.clamp(0.36 + drawDist * 0.0038, 0.36, 2.4);
                    AABB anchorBox = new AABB(
                            drawCenter.x - beamHalf, drawCenter.y - 0.5, drawCenter.z - beamHalf,
                            drawCenter.x + beamHalf, drawCenter.y + 0.5, drawCenter.z + beamHalf
                    );
                    double topY = Math.max(drawSurfaceY + aboveSurfH, drawCenter.y + aboveSurfH + 24.0);
                    double effectiveH = Math.max(24.0, topY - anchorBox.maxY);
                    emitBeaconColumn(target, anchorBox, base.rgb(), baseOutlineAlpha * pulseMul * cacheMul, baseFillAlpha * pulseMul * cacheMul, strokeW, effectiveH, beamHalf);
                }

                // 3. Concentric bullseye target rings right on the surface terrain above the base
                if (drawRings && !projected) {
                    Vec3 surfPos = new Vec3(base.center().x, base.surfaceY() + 0.16, base.center().z);
                    float outerR = (float) (3.0 + Math.min(7.5, drawDist * 0.02));
                    float innerR = outerR * 0.52f;
                    int outerArgb = ColorUtil.withAlpha(base.rgb(), Math.max(0.82f, baseOutlineAlpha) * pulseMul * cacheMul);
                    int innerArgb = ColorUtil.withAlpha(ColorUtil.brighten(base.rgb(), 0.35f), Math.max(0.88f, baseOutlineAlpha) * pulseMul * cacheMul);
                    new CircleGizmo(surfPos, outerR, CircleGizmo.Plane.XZ, GizmoStyle.stroke(outerArgb, Math.max(2.4f, strokeW))).emit(target, 1.0f);
                    new CircleGizmo(surfPos, innerR, CircleGizmo.Plane.XZ, GizmoStyle.stroke(innerArgb, Math.max(2.0f, strokeW * 0.85f))).emit(target, 1.0f);
                }

                // 4. Two-line floating surface tag (Status + Depth + True Distance, and exact clues below)
                if (drawTags) {
                    float scale = computeTextScale(drawDist) * 1.28f;
                    int titleArgb = ColorUtil.withAlpha(ColorUtil.brighten(base.rgb(), 0.42f), 1.0f);
                    int subArgb = ColorUtil.withAlpha(0xF1F5F9, 0.95f);
                    double baseY = drawSurfaceY + 3.8 + Math.min(16.0, drawDist * 0.032);
                    Vec3 titlePos = new Vec3(drawCenter.x, baseY, drawCenter.z);
                    target.addText(titlePos, base.titleTag(), TextGizmo.Style.forColorAndCentered(titleArgb).withScale(scale));
                    if (base.evidenceTag() != null && !base.evidenceTag().isEmpty()) {
                        double offset = 1.1 + Math.min(7.0, drawDist * 0.016);
                        Vec3 subPos = new Vec3(drawCenter.x, baseY - offset, drawCenter.z);
                        target.addText(subPos, base.evidenceTag(), TextGizmo.Style.forColorAndCentered(subArgb).withScale(scale * 0.82f));
                    }
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(base.rgb(), tracerAlpha * cacheMul);
                    Vec3 surfTarget = new Vec3(drawCenter.x, drawSurfaceY + 1.0, drawCenter.z);
                    target.addLine(tracerOrigin, surfTarget, tracerArgb, Math.max(1.2f, strokeW * 0.8f));
                }
            }
        }

        // Render DebrisFinder Ancient Debris highlights, beams, vein labels & tracers
        if (debrisMod != null && debrisMod.isEnabled() && !debrisBoxes.isEmpty()) {
            DrawableGizmoPrimitives target = debrisMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            DebrisFinderModule.RenderMode mode = debrisMod.renderMode.get();

            float baseOutlineAlpha = debrisMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = debrisMod.fillOpacity.getFloat() / 100.0f;
            float baseWidth = debrisMod.lineWidth.getFloat();
            boolean drawBeams = debrisMod.skyBeams.get() || mode == DebrisFinderModule.RenderMode.BEACON;
            double beamH = debrisMod.beamHeight.get();
            boolean drawLabels = debrisMod.showLabels.get();
            boolean drawTracers = debrisMod.tracers.get();
            float tracerAlpha = debrisMod.tracerOpacity.getFloat() / 100.0f;

            float pulseMul = (mode == DebrisFinderModule.RenderMode.PULSE)
                    ? ColorUtil.pulseFactor(debrisMod.pulseSpeed.get())
                    : 1.0f;

            for (DebrisBoxHighlight item : debrisBoxes) {
                float cacheMul = item.loaded() ? 1.0f : 0.78f;
                int outlineArgb = ColorUtil.withAlpha(item.rgb(), baseOutlineAlpha * pulseMul * cacheMul);
                int fillArgb = ColorUtil.withAlpha(item.rgb(), baseFillAlpha * pulseMul * cacheMul);

                switch (mode) {
                    case BOTH, PULSE, BEACON -> emitBox(target, item.box(), outlineArgb, fillArgb, baseWidth, true, true);
                    case OUTLINE -> emitBox(target, item.box(), outlineArgb, 0, baseWidth, true, false);
                    case FILL -> emitBox(target, item.box(), 0, fillArgb, baseWidth, false, true);
                    case CORNERS -> {
                        if (baseFillAlpha > 0.01f) {
                            emitBox(target, item.box(), 0, fillArgb, baseWidth, false, true);
                        }
                        if (baseOutlineAlpha > 0.01f) {
                            emitCorners(target, item.box(), outlineArgb, baseWidth);
                        }
                    }
                }
            }

            int veinLabels = 0;
            for (DebrisVeinHighlight vein : debrisVeins) {
                float cacheMul = vein.loaded() ? 1.0f : 0.78f;
                if (drawBeams) {
                    AABB anchorBox = new AABB(
                            vein.center().x - 0.25, vein.center().y - 0.5, vein.center().z - 0.25,
                            vein.center().x + 0.25, vein.center().y + 0.5, vein.center().z + 0.25
                    );
                    emitBeaconColumn(target, anchorBox, vein.rgb(), baseOutlineAlpha * pulseMul * cacheMul, baseFillAlpha * pulseMul * cacheMul, baseWidth, beamH, 0.16);
                }

                if (drawLabels && veinLabels < 48) {
                    float scale = computeTextScale(vein.distance());
                    int labelArgb = ColorUtil.withAlpha(ColorUtil.brighten(vein.rgb(), 0.4f), 1.0f);
                    Vec3 labelPos = new Vec3(vein.center().x, vein.center().y + 0.95 + Math.min(2.2, vein.distance() * 0.012), vein.center().z);
                    target.addText(labelPos, vein.label(), TextGizmo.Style.forColorAndCentered(labelArgb).withScale(scale));
                    veinLabels++;
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(vein.rgb(), tracerAlpha * cacheMul);
                    target.addLine(tracerOrigin, vein.center(), tracerArgb, Math.max(1.0f, baseWidth * 0.75f));
                }
            }
        }

        // Render Freecam parked-body return marker
        if (bodyMarker != null) {
            int outlineArgb = ColorUtil.withAlpha(bodyMarker.rgb(), 0.92f);
            int fillArgb = ColorUtil.withAlpha(bodyMarker.rgb(), 0.16f);
            emitBox(alwaysOnTopPrimitives, bodyMarker.box(), outlineArgb, fillArgb, 2.2f, true, true);
            if (bodyMarker.distance() > 2.0) {
                float scale = computeTextScale(bodyMarker.distance());
                String label = "BODY • " + Math.round(bodyMarker.distance()) + "m";
                alwaysOnTopPrimitives.addText(bodyMarker.topCenter(), label,
                        TextGizmo.Style.forColorAndCentered(ColorUtil.withAlpha(ColorUtil.brighten(bodyMarker.rgb(), 0.35f), 1.0f)).withScale(scale));
            }
        }

        if (!standardPrimitives.isEmpty()) {
            standardPrimitives.submit(context.submitNodeCollector(), context.levelState().cameraRenderState, false);
        }
        if (!alwaysOnTopPrimitives.isEmpty()) {
            alwaysOnTopPrimitives.submit(context.submitNodeCollector(), context.levelState().cameraRenderState, true);
        }
    }

    private static double horizDistSq(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return dx * dx + dz * dz;
    }

    private static double computeDistanceExpansion(double dist) {
        if (dist <= 48.0) return 0.0;
        return Math.min(1.35, (dist - 48.0) * 0.0065);
    }

    private static float computeTextScale(double dist) {
        return (float) Math.clamp(0.42 + dist * 0.0085, 0.42, 3.6);
    }

    private static void emitBox(GizmoPrimitives out, AABB box, int outlineArgb, int fillArgb, float width, boolean stroke, boolean fill) {
        boolean hasStroke = stroke && ((outlineArgb >>> 24) > 0);
        boolean hasFill = fill && ((fillArgb >>> 24) > 0);
        if (!hasStroke && !hasFill) return;

        GizmoStyle style;
        if (hasStroke && hasFill) {
            style = GizmoStyle.strokeAndFill(outlineArgb, width, fillArgb);
        } else if (hasStroke) {
            style = GizmoStyle.stroke(outlineArgb, width);
        } else {
            style = GizmoStyle.fill(fillArgb);
        }
        new CuboidGizmo(box, style, false).emit(out, 1.0f);
    }

    private static void emitCorners(GizmoPrimitives out, AABB b, int argb, float width) {
        double minX = b.minX, minY = b.minY, minZ = b.minZ;
        double maxX = b.maxX, maxY = b.maxY, maxZ = b.maxZ;
        double lx = Math.min(0.45, (maxX - minX) * 0.30);
        double ly = Math.min(0.45, (maxY - minY) * 0.30);
        double lz = Math.min(0.45, (maxZ - minZ) * 0.30);

        double[] xs = {minX, maxX};
        double[] ys = {minY, maxY};
        double[] zs = {minZ, maxZ};

        for (int xi = 0; xi < 2; xi++) {
            double x = xs[xi];
            double dx = (xi == 0) ? lx : -lx;
            for (int yi = 0; yi < 2; yi++) {
                double y = ys[yi];
                double dy = (yi == 0) ? ly : -ly;
                for (int zi = 0; zi < 2; zi++) {
                    double z = zs[zi];
                    double dz = (zi == 0) ? lz : -lz;
                    Vec3 corner = new Vec3(x, y, z);
                    out.addLine(corner, new Vec3(x + dx, y, z), argb, width);
                    out.addLine(corner, new Vec3(x, y + dy, z), argb, width);
                    out.addLine(corner, new Vec3(x, y, z + dz), argb, width);
                }
            }
        }
    }

    private static void emitFlatPlates(GizmoPrimitives out, AABB b, int outlineArgb, int fillArgb, float width) {
        double[] ys = {b.minY + 0.01, b.maxY - 0.01};
        boolean hasFill = (fillArgb >>> 24) > 0;
        boolean hasOutline = (outlineArgb >>> 24) > 0;

        for (double y : ys) {
            Vec3 p0 = new Vec3(b.minX, y, b.minZ);
            Vec3 p1 = new Vec3(b.maxX, y, b.minZ);
            Vec3 p2 = new Vec3(b.maxX, y, b.maxZ);
            Vec3 p3 = new Vec3(b.minX, y, b.maxZ);

            if (hasFill) {
                out.addQuad(p0, p1, p2, p3, fillArgb);
                out.addQuad(p3, p2, p1, p0, fillArgb);
            }
            if (hasOutline) {
                out.addLine(p0, p1, outlineArgb, width);
                out.addLine(p1, p2, outlineArgb, width);
                out.addLine(p2, p3, outlineArgb, width);
                out.addLine(p3, p0, outlineArgb, width);
            }
        }
    }

    private static void emitBeaconColumn(GizmoPrimitives out, AABB box, int rgb, float outlineAlpha, float fillAlpha, float width, double height, double halfWidth) {
        Vec3 c = box.getCenter();
        double y0 = box.maxY;
        double y1 = box.maxY + Math.max(8.0, height);

        AABB beamBox = new AABB(c.x - halfWidth, y0, c.z - halfWidth, c.x + halfWidth, y1, c.z + halfWidth);
        int beamFill = ColorUtil.withAlpha(rgb, Math.clamp(fillAlpha * 0.65f, 0.05f, 0.42f));
        int beamOutline = ColorUtil.withAlpha(rgb, Math.clamp(outlineAlpha * 0.72f, 0.14f, 0.88f));
        emitBox(out, beamBox, beamOutline, beamFill, Math.max(1.0f, width * 0.65f), outlineAlpha > 0.01f, fillAlpha > 0.01f);
    }

    private static AABB createBlockBox(BlockPos pos, double inset, double expand) {
        double delta = Math.clamp(inset, 0.0, 0.4) - expand;
        return new AABB(
                pos.getX() + delta, pos.getY() + delta, pos.getZ() + delta,
                pos.getX() + 1.0 - delta, pos.getY() + 1.0 - delta, pos.getZ() + 1.0 - delta
        );
    }

    private static AABB createMergedBox(BlockPos a, BlockPos b, double inset, double expand) {
        double delta = Math.clamp(inset, 0.0, 0.4) - expand;
        double minX = Math.min(a.getX(), b.getX()) + delta;
        double minY = Math.min(a.getY(), b.getY()) + delta;
        double minZ = Math.min(a.getZ(), b.getZ()) + delta;
        double maxX = Math.max(a.getX(), b.getX()) + 1.0 - delta;
        double maxY = Math.max(a.getY(), b.getY()) + 1.0 - delta;
        double maxZ = Math.max(a.getZ(), b.getZ()) + 1.0 - delta;
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static int resolveStorageColor(StorageFinderModule mod, int perTypeRgb, BlockPos pos, double dist, double maxRange) {
        return switch (mod.colorMode.get()) {
            case PER_TYPE -> perTypeRgb;
            case UNIFIED -> mod.unifiedColor.getRgb();
            case DISTANCE -> {
                float t = (float) Math.clamp(dist / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.unifiedColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 13 + pos.getY() * 7 + pos.getZ() * 17) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int resolveSpawnerColor(SpawnerFinderModule mod, int customRgb, BlockPos pos, double dist, double maxRange) {
        return switch (mod.colorMode.get()) {
            case CUSTOM, MOB_TYPE -> customRgb;
            case DISTANCE -> {
                float t = (float) Math.clamp(dist / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.spawnerColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 11 + pos.getY() * 5 + pos.getZ() * 19) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int resolveSoundColor(SoundFinderModule mod, int catRgb, BlockPos pos, double dist, double maxRange) {
        return switch (mod.colorMode.get()) {
            case BY_CATEGORY -> catRgb;
            case UNIFIED -> mod.unifiedColor.getRgb();
            case DISTANCE -> {
                float t = (float) Math.clamp(dist / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.unifiedColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 9 + pos.getY() * 13 + pos.getZ() * 7) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int resolveBaseColor(BaseFinderModule mod, int tierRgb, BlockPos pos, double dist, double maxRange) {
        return switch (mod.colorMode.get()) {
            case BY_CONFIDENCE -> tierRgb;
            case UNIFIED -> mod.unifiedColor.getRgb();
            case DISTANCE -> {
                float t = (float) Math.clamp(dist / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.unifiedColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 7 + pos.getY() * 11 + pos.getZ() * 13) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int resolveDebrisColor(DebrisFinderModule mod, BlockPos pos, double dist, double maxRange) {
        return switch (mod.colorMode.get()) {
            case CUSTOM -> mod.debrisColor.getRgb();
            case Y_LEVEL -> pos.getY() <= 24 ? mod.debrisColor.getRgb() : mod.highYColor.getRgb();
            case DISTANCE -> {
                float t = (float) Math.clamp(dist / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.debrisColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 13 + pos.getY() * 7 + pos.getZ() * 17) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int mobKeyColor(String mobKey, int fallback) {
        if (mobKey == null || mobKey.isEmpty()) return fallback;
        return switch (mobKey) {
            case "zombie", "husk", "drowned", "zombie_villager" -> 0x4ADE80;
            case "skeleton", "stray", "bogged", "wither_skeleton" -> 0xE2E8F0;
            case "spider" -> 0xEF4444;
            case "cave_spider" -> 0x14B8A6;
            case "blaze" -> 0xF59E0B;
            case "magma_cube" -> 0xDC2626;
            case "silverfish" -> 0x94A3B8;
            case "breeze" -> 0x38BDF8;
            case "slime" -> 0x84CC16;
            default -> fallback;
        };
    }

    private static int dyeColorToRgb(DyeColor dye) {
        if (dye == null) return 0x9768B8;
        return switch (dye) {
            case WHITE -> 0xF9FFFE;
            case ORANGE -> 0xF9801D;
            case MAGENTA -> 0xC74EBD;
            case LIGHT_BLUE -> 0x3AB3DA;
            case YELLOW -> 0xFED83D;
            case LIME -> 0x80C71F;
            case PINK -> 0xF38BAA;
            case GRAY -> 0x474F52;
            case LIGHT_GRAY -> 0x9D9D97;
            case CYAN -> 0x169C9C;
            case PURPLE -> 0x8932B8;
            case BLUE -> 0x3C44AA;
            case BROWN -> 0x835432;
            case GREEN -> 0x5E7C16;
            case RED -> 0xB02E26;
            case BLACK -> 0x262630;
        };
    }
}
