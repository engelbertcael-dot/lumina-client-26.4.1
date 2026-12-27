package com.lumina.client.render;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.SpawnerFinderModule;
import com.lumina.client.module.impl.StorageFinderModule;
import com.lumina.client.util.ColorUtil;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.gizmos.DrawableGizmoPrimitives;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gizmos.CircleGizmo;
import net.minecraft.gizmos.CuboidGizmo;
import net.minecraft.gizmos.GizmoPrimitives;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.DropperBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class FinderRenderer {
    private record StorageHighlight(
            AABB box,
            int rgb,
            double distanceSq
    ) {
    }

    private record SpawnerHighlight(
            AABB box,
            Vec3 center,
            int rgb,
            float activationRadius,
            double distanceSq
    ) {
    }

    private static volatile List<StorageHighlight> extractedStorages = List.of();
    private static volatile List<SpawnerHighlight> extractedSpawners = List.of();
    private static volatile Vec3 extractedTracerOrigin = Vec3.ZERO;

    private FinderRenderer() {
    }

    public static void register() {
        LevelExtractionEvents.END_EXTRACTION.register(FinderRenderer::onEndExtraction);
        LevelRenderEvents.BEFORE_GIZMOS.register(FinderRenderer::onBeforeGizmos);
    }

    private static void onEndExtraction(LevelExtractionContext context) {
        ClientLevel level = context.level();
        Camera camera = context.camera();
        if (level == null || camera == null) {
            extractedStorages = List.of();
            extractedSpawners = List.of();
            return;
        }

        StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
        SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);

        boolean scanStorage = storageMod != null && storageMod.isEnabled();
        boolean scanSpawner = spawnerMod != null && spawnerMod.isEnabled();

        if (!scanStorage && !scanSpawner) {
            if (storageMod != null) storageMod.setLastFoundCount(0);
            if (spawnerMod != null) spawnerMod.setLastFoundCount(0);
            extractedStorages = List.of();
            extractedSpawners = List.of();
            return;
        }

        Vec3 camPos = camera.position();
        Vector3fc forward = camera.forwardVector();
        extractedTracerOrigin = camPos.add(forward.x() * 0.45, forward.y() * 0.45, forward.z() * 0.45);

        double storageRange = scanStorage ? storageMod.maxRange.get() : 0.0;
        double spawnerRange = scanSpawner ? spawnerMod.maxRange.get() : 0.0;
        double storageRangeSq = storageRange * storageRange;
        double spawnerRangeSq = spawnerRange * spawnerRange;

        double maxScanRange = Math.max(storageRange, spawnerRange);
        int chunkRadius = Math.min(20, (int) Math.ceil(maxScanRange / 16.0) + 1);
        int centerChunkX = (int) Math.floor(camPos.x) >> 4;
        int centerChunkZ = (int) Math.floor(camPos.z) >> 4;

        List<StorageHighlight> storages = scanStorage ? new ArrayList<>() : List.of();
        List<SpawnerHighlight> spawners = scanSpawner ? new ArrayList<>() : List.of();
        Set<BlockPos> mergedDoubleChests = scanStorage && storageMod.mergeDoubleChests.get() ? new HashSet<>() : null;

        double storageInset = scanStorage ? storageMod.boxShrink.get() : 0.0;
        double spawnerInset = scanSpawner ? spawnerMod.boxShrink.get() : 0.0;

        for (int dx = -chunkRadius; dx <= chunkRadius; dx++) {
            for (int dz = -chunkRadius; dz <= chunkRadius; dz++) {
                LevelChunk chunk = level.getChunkSource().getChunk(centerChunkX + dx, centerChunkZ + dz, ChunkStatus.FULL, false);
                if (chunk == null) continue;

                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (be == null || be.isRemoved()) continue;
                    BlockPos pos = be.getBlockPos();
                    double cx = pos.getX() + 0.5;
                    double cy = pos.getY() + 0.5;
                    double cz = pos.getZ() + 0.5;
                    double distSq = camPos.distanceToSqr(cx, cy, cz);

                    if (scanStorage && distSq <= storageRangeSq) {
                        extractStorageEntity(level, be, pos, distSq, storageRange, storageInset, storageMod, mergedDoubleChests, storages);
                    }

                    if (scanSpawner && distSq <= spawnerRangeSq) {
                        extractSpawnerEntity(level, be, pos, distSq, spawnerRange, spawnerInset, spawnerMod, spawners);
                    }
                }
            }
        }

        if (storageMod != null) storageMod.setLastFoundCount(storages.size());
        if (spawnerMod != null) spawnerMod.setLastFoundCount(spawners.size());
        extractedStorages = storages;
        extractedSpawners = spawners;
    }

    private static void extractStorageEntity(
            ClientLevel level,
            BlockEntity be,
            BlockPos pos,
            double distSq,
            double maxRange,
            double inset,
            StorageFinderModule mod,
            Set<BlockPos> mergedDoubleChests,
            List<StorageHighlight> out
    ) {
        if (be instanceof ChestBlockEntity) {
            if (!mod.chests.get()) return;
            if (mergedDoubleChests != null && mergedDoubleChests.contains(pos)) return;

            AABB box = createBlockBox(pos, inset);
            if (mergedDoubleChests != null) {
                BlockState state = be.getBlockState();
                if (state.getBlock() instanceof ChestBlock) {
                    DoubleBlockCombiner.BlockType type = ChestBlock.getBlockType(state);
                    if (type != DoubleBlockCombiner.BlockType.SINGLE) {
                        BlockPos connected = ChestBlock.getConnectedBlockPos(pos, state);
                        if (connected != null && !connected.equals(pos)) {
                            mergedDoubleChests.add(pos);
                            mergedDoubleChests.add(connected);
                            box = createMergedBox(pos, connected, inset);
                        }
                    }
                }
            }
            int rgb = resolveStorageColor(mod, mod.chestColor.getRgb(), pos, distSq, maxRange);
            out.add(new StorageHighlight(box, rgb, distSq));
        } else if (be instanceof ShulkerBoxBlockEntity shulker) {
            if (!mod.shulkers.get()) return;
            int baseRgb = mod.useShulkerDyeColor.get()
                    ? dyeColorToRgb(shulker.getColor())
                    : mod.shulkerColor.getRgb();
            int rgb = resolveStorageColor(mod, baseRgb, pos, distSq, maxRange);
            out.add(new StorageHighlight(createBlockBox(pos, inset), rgb, distSq));
        } else if (be instanceof DropperBlockEntity) {
            if (!mod.droppers.get()) return;
            int rgb = resolveStorageColor(mod, mod.dropperColor.getRgb(), pos, distSq, maxRange);
            out.add(new StorageHighlight(createBlockBox(pos, inset), rgb, distSq));
        } else if (be instanceof EnderChestBlockEntity) {
            if (!mod.enderChests.get()) return;
            int rgb = resolveStorageColor(mod, mod.enderChestColor.getRgb(), pos, distSq, maxRange);
            out.add(new StorageHighlight(createBlockBox(pos, inset), rgb, distSq));
        } else if (be instanceof BarrelBlockEntity) {
            if (!mod.barrels.get()) return;
            int rgb = resolveStorageColor(mod, mod.barrelColor.getRgb(), pos, distSq, maxRange);
            out.add(new StorageHighlight(createBlockBox(pos, inset), rgb, distSq));
        }
    }

    private static void extractSpawnerEntity(
            ClientLevel level,
            BlockEntity be,
            BlockPos pos,
            double distSq,
            double maxRange,
            double inset,
            SpawnerFinderModule mod,
            List<SpawnerHighlight> out
    ) {
        if (be instanceof SpawnerBlockEntity spawnerBe) {
            if (!mod.mobSpawners.get()) return;
            int baseRgb = mod.spawnerColor.getRgb();
            if (mod.colorMode.get() == SpawnerFinderModule.ColorMode.MOB_TYPE) {
                baseRgb = resolveMobSpawnerColor(level, spawnerBe, pos, baseRgb);
            }
            int rgb = resolveSpawnerColor(mod, baseRgb, pos, distSq, maxRange);
            Vec3 center = Vec3.atCenterOf(pos);
            out.add(new SpawnerHighlight(createBlockBox(pos, inset), center, rgb, 16.0f, distSq));
        } else if (be instanceof TrialSpawnerBlockEntity trialBe) {
            if (!mod.trialSpawners.get()) return;
            int baseRgb = mod.trialSpawnerColor.getRgb();
            if (mod.colorMode.get() == SpawnerFinderModule.ColorMode.MOB_TYPE) {
                baseRgb = resolveTrialSpawnerColor(level, trialBe, baseRgb);
            }
            int rgb = resolveSpawnerColor(mod, baseRgb, pos, distSq, maxRange);
            float radius = 14.0f;
            try {
                radius = Math.max(4.0f, trialBe.getTrialSpawner().getRequiredPlayerRange());
            } catch (Exception ignored) {
            }
            Vec3 center = Vec3.atCenterOf(pos);
            out.add(new SpawnerHighlight(createBlockBox(pos, inset), center, rgb, radius, distSq));
        }
    }

    private static void onBeforeGizmos(LevelSubmitContext context) {
        StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
        SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);

        List<StorageHighlight> storages = extractedStorages;
        List<SpawnerHighlight> spawners = extractedSpawners;

        if ((storages.isEmpty() || storageMod == null || !storageMod.isEnabled())
                && (spawners.isEmpty() || spawnerMod == null || !spawnerMod.isEnabled())) {
            return;
        }

        DrawableGizmoPrimitives standardPrimitives = new DrawableGizmoPrimitives();
        DrawableGizmoPrimitives alwaysOnTopPrimitives = new DrawableGizmoPrimitives();
        Vec3 tracerOrigin = extractedTracerOrigin;

        // Render StorageFinder highlights
        if (storageMod != null && storageMod.isEnabled() && !storages.isEmpty()) {
            DrawableGizmoPrimitives target = storageMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            StorageFinderModule.RenderMode mode = storageMod.renderMode.get();

            float baseOutlineAlpha = storageMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = storageMod.fillOpacity.getFloat() / 100.0f;
            float lineWidth = storageMod.lineWidth.getFloat();
            boolean drawTracers = storageMod.tracers.get();
            float tracerAlpha = storageMod.tracerOpacity.getFloat() / 100.0f;

            float pulseMul = (mode == StorageFinderModule.RenderMode.PULSE)
                    ? ColorUtil.pulseFactor(storageMod.pulseSpeed.get())
                    : 1.0f;

            for (StorageHighlight item : storages) {
                int outlineArgb = ColorUtil.withAlpha(item.rgb(), baseOutlineAlpha * pulseMul);
                int fillArgb = ColorUtil.withAlpha(item.rgb(), baseFillAlpha * pulseMul);

                switch (mode) {
                    case BOTH, PULSE -> emitBox(target, item.box(), outlineArgb, fillArgb, lineWidth, true, true);
                    case OUTLINE -> emitBox(target, item.box(), outlineArgb, 0, lineWidth, true, false);
                    case FILL -> emitBox(target, item.box(), 0, fillArgb, lineWidth, false, true);
                    case CORNERS -> {
                        if (baseFillAlpha > 0.01f) {
                            emitBox(target, item.box(), 0, fillArgb, lineWidth, false, true);
                        }
                        if (baseOutlineAlpha > 0.01f) {
                            emitCorners(target, item.box(), outlineArgb, lineWidth);
                        }
                    }
                    case FLAT -> emitFlatPlates(target, item.box(), outlineArgb, fillArgb, lineWidth);
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(item.rgb(), tracerAlpha);
                    target.addLine(tracerOrigin, item.box().getCenter(), tracerArgb, Math.max(1.0f, lineWidth * 0.75f));
                }
            }
        }

        // Render SpawnerFinder highlights
        if (spawnerMod != null && spawnerMod.isEnabled() && !spawners.isEmpty()) {
            DrawableGizmoPrimitives target = spawnerMod.throughWalls.get() ? alwaysOnTopPrimitives : standardPrimitives;
            SpawnerFinderModule.RenderMode mode = spawnerMod.renderMode.get();

            float baseOutlineAlpha = spawnerMod.outlineOpacity.getFloat() / 100.0f;
            float baseFillAlpha = spawnerMod.fillOpacity.getFloat() / 100.0f;
            float lineWidth = spawnerMod.lineWidth.getFloat();
            boolean drawRing = spawnerMod.activationRangeRing.get();
            boolean drawTracers = spawnerMod.tracers.get();
            float tracerAlpha = spawnerMod.tracerOpacity.getFloat() / 100.0f;

            float pulseMul = (mode == SpawnerFinderModule.RenderMode.PULSE)
                    ? ColorUtil.pulseFactor(spawnerMod.pulseSpeed.get())
                    : 1.0f;

            for (SpawnerHighlight item : spawners) {
                int outlineArgb = ColorUtil.withAlpha(item.rgb(), baseOutlineAlpha * pulseMul);
                int fillArgb = ColorUtil.withAlpha(item.rgb(), baseFillAlpha * pulseMul);

                switch (mode) {
                    case BOTH, PULSE -> emitBox(target, item.box(), outlineArgb, fillArgb, lineWidth, true, true);
                    case OUTLINE -> emitBox(target, item.box(), outlineArgb, 0, lineWidth, true, false);
                    case FILL -> emitBox(target, item.box(), 0, fillArgb, lineWidth, false, true);
                    case CORNERS -> {
                        if (baseFillAlpha > 0.01f) {
                            emitBox(target, item.box(), 0, fillArgb, lineWidth, false, true);
                        }
                        if (baseOutlineAlpha > 0.01f) {
                            emitCorners(target, item.box(), outlineArgb, lineWidth);
                        }
                    }
                    case BEACON -> {
                        emitBox(target, item.box(), outlineArgb, fillArgb, lineWidth, true, true);
                        emitBeaconColumn(target, item.box(), item.rgb(), baseOutlineAlpha, baseFillAlpha, lineWidth);
                    }
                }

                if (drawRing && baseOutlineAlpha > 0.01f) {
                    int ringColor = ColorUtil.withAlpha(item.rgb(), Math.min(1.0f, baseOutlineAlpha * 0.72f));
                    new CircleGizmo(item.center(), item.activationRadius(), CircleGizmo.Plane.XZ,
                            GizmoStyle.stroke(ringColor, Math.max(1.25f, lineWidth * 0.8f)))
                            .emit(target, 1.0f);
                }

                if (drawTracers && tracerAlpha > 0.01f) {
                    int tracerArgb = ColorUtil.withAlpha(item.rgb(), tracerAlpha);
                    target.addLine(tracerOrigin, item.center(), tracerArgb, Math.max(1.0f, lineWidth * 0.8f));
                }
            }
        }

        if (!standardPrimitives.isEmpty()) {
            standardPrimitives.submit(context.submitNodeCollector(), context.levelState().cameraRenderState, false);
        }
        if (!alwaysOnTopPrimitives.isEmpty()) {
            alwaysOnTopPrimitives.submit(context.submitNodeCollector(), context.levelState().cameraRenderState, true);
        }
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
        double lx = Math.min(0.28, (maxX - minX) * 0.30);
        double ly = Math.min(0.28, (maxY - minY) * 0.30);
        double lz = Math.min(0.28, (maxZ - minZ) * 0.30);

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

    private static void emitBeaconColumn(GizmoPrimitives out, AABB box, int rgb, float outlineAlpha, float fillAlpha, float width) {
        Vec3 c = box.getCenter();
        double half = 0.22;
        double y0 = box.maxY;
        double y1 = box.maxY + 48.0;

        AABB beamBox = new AABB(c.x - half, y0, c.z - half, c.x + half, y1, c.z + half);
        int beamFill = ColorUtil.withAlpha(rgb, Math.clamp(fillAlpha * 0.65f, 0.04f, 0.45f));
        int beamOutline = ColorUtil.withAlpha(rgb, Math.clamp(outlineAlpha * 0.65f, 0.1f, 0.85f));
        emitBox(out, beamBox, beamOutline, beamFill, Math.max(1.0f, width * 0.65f), outlineAlpha > 0.01f, fillAlpha > 0.01f);
    }

    private static AABB createBlockBox(BlockPos pos, double inset) {
        double i = Math.clamp(inset, 0.0, 0.4);
        return new AABB(
                pos.getX() + i, pos.getY() + i, pos.getZ() + i,
                pos.getX() + 1.0 - i, pos.getY() + 1.0 - i, pos.getZ() + 1.0 - i
        );
    }

    private static AABB createMergedBox(BlockPos a, BlockPos b, double inset) {
        double i = Math.clamp(inset, 0.0, 0.4);
        double minX = Math.min(a.getX(), b.getX()) + i;
        double minY = Math.min(a.getY(), b.getY()) + i;
        double minZ = Math.min(a.getZ(), b.getZ()) + i;
        double maxX = Math.max(a.getX(), b.getX()) + 1.0 - i;
        double maxY = Math.max(a.getY(), b.getY()) + 1.0 - i;
        double maxZ = Math.max(a.getZ(), b.getZ()) + 1.0 - i;
        return new AABB(minX, minY, minZ, maxX, maxY, maxZ);
    }

    private static int resolveStorageColor(StorageFinderModule mod, int perTypeRgb, BlockPos pos, double distSq, double maxRange) {
        return switch (mod.colorMode.get()) {
            case PER_TYPE -> perTypeRgb;
            case UNIFIED -> mod.unifiedColor.getRgb();
            case DISTANCE -> {
                float t = (float) Math.clamp(Math.sqrt(distSq) / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.unifiedColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 13 + pos.getY() * 7 + pos.getZ() * 17) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int resolveSpawnerColor(SpawnerFinderModule mod, int customRgb, BlockPos pos, double distSq, double maxRange) {
        return switch (mod.colorMode.get()) {
            case CUSTOM, MOB_TYPE -> customRgb;
            case DISTANCE -> {
                float t = (float) Math.clamp(Math.sqrt(distSq) / Math.max(1.0, maxRange), 0.0, 1.0);
                yield ColorUtil.lerpRgb(mod.spawnerColor.getRgb(), mod.farColor.getRgb(), t);
            }
            case RAINBOW -> {
                double spatialOffset = ((pos.getX() * 11 + pos.getY() * 5 + pos.getZ() * 19) & 0xFF) / 255.0 * 0.35;
                yield ColorUtil.rainbowRgb(mod.rainbowSpeed.get(), spatialOffset);
            }
        };
    }

    private static int resolveMobSpawnerColor(ClientLevel level, SpawnerBlockEntity spawnerBe, BlockPos pos, int fallback) {
        try {
            Entity entity = spawnerBe.getSpawner().getOrCreateDisplayEntity(level, pos);
            return entityColorFromEntity(entity, fallback);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int resolveTrialSpawnerColor(ClientLevel level, TrialSpawnerBlockEntity trialBe, int fallback) {
        try {
            Entity entity = trialBe.getTrialSpawner().getStateData()
                    .getOrCreateDisplayEntity(trialBe.getTrialSpawner(), level, trialBe.getState());
            return entityColorFromEntity(entity, fallback);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private static int entityColorFromEntity(Entity entity, int fallback) {
        if (entity == null) return fallback;
        Identifier key = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
        if (key == null) return fallback;
        return switch (key.getPath()) {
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
        if (dye == null) return 0x9768B8; // Default undyed shulker purple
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
