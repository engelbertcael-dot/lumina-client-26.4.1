package com.lumina.client.world;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.SpawnerFinderModule;
import com.lumina.client.module.impl.StorageFinderModule;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.DropperBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public class WorldDiscoveryCache {
    public enum StorageKind {
        CHEST("Chest"),
        SHULKER("Shulker"),
        DROPPER("Dropper"),
        DISPENSER("Dispenser"),
        HOPPER("Hopper"),
        ENDER_CHEST("Ender Chest"),
        BARREL("Barrel"),
        FURNACE("Furnace"),
        CRAFTER("Crafter");

        public final String label;

        StorageKind(String label) {
            this.label = label;
        }
    }

    public record CachedStorage(
            BlockPos pos,
            BlockPos connectedPos,
            StorageKind kind,
            DyeColor shulkerDye,
            int surfaceY,
            long chunkKey
    ) {
        public Vec3 center() {
            if (connectedPos != null && !connectedPos.equals(pos)) {
                return new Vec3(
                        (pos.getX() + connectedPos.getX()) * 0.5 + 0.5,
                        (pos.getY() + connectedPos.getY()) * 0.5 + 0.5,
                        (pos.getZ() + connectedPos.getZ()) * 0.5 + 0.5
                );
            }
            return Vec3.atCenterOf(pos);
        }

        public int depthBelowSurface() {
            return Math.max(0, surfaceY - pos.getY());
        }
    }

    public record CachedSpawner(
            BlockPos pos,
            boolean trial,
            String mobKey,
            String mobLabel,
            float activationRadius,
            int surfaceY,
            long chunkKey
    ) {
        public Vec3 center() {
            return Vec3.atCenterOf(pos);
        }

        public int depthBelowSurface() {
            return Math.max(0, surfaceY - pos.getY());
        }
    }

    public record StashCluster(
            Vec3 center,
            BlockPos anchor,
            int surfaceY,
            int count,
            int chestCount,
            int shulkerCount,
            int dropperCount
    ) {
        public int depthBelowSurface() {
            return Math.max(0, surfaceY - anchor.getY());
        }
    }

    private final Map<Long, List<CachedStorage>> storageByChunk = new ConcurrentHashMap<>();
    private final Map<Long, List<CachedSpawner>> spawnerByChunk = new ConcurrentHashMap<>();
    private final Set<Long> loadedChunks = ConcurrentHashMap.newKeySet();

    private final Set<BlockPos> alertedSpawners = ConcurrentHashMap.newKeySet();
    private final Set<Long> alertedStashRegions = ConcurrentHashMap.newKeySet();

    private volatile String activeDimensionKey = "";
    private volatile List<StashCluster> cachedClusters = List.of();
    private volatile int totalStorageCount = 0;
    private volatile int totalSpawnerCount = 0;
    private volatile boolean clustersDirty = true;
    private int scanTickCounter = 0;

    public void clear() {
        storageByChunk.clear();
        spawnerByChunk.clear();
        loadedChunks.clear();
        alertedSpawners.clear();
        alertedStashRegions.clear();
        cachedClusters = List.of();
        totalStorageCount = 0;
        totalSpawnerCount = 0;
        clustersDirty = true;
    }

    public void ensureDimension(ClientLevel level) {
        if (level == null) {
            if (!activeDimensionKey.isEmpty()) {
                activeDimensionKey = "";
                clear();
            }
            return;
        }
        String dimKey = level.dimension().identifier().toString();
        if (!dimKey.equals(activeDimensionKey)) {
            activeDimensionKey = dimKey;
            clear();
        }
    }

    public void onChunkLoad(ClientLevel level, LevelChunk chunk) {
        if (level == null || chunk == null) return;
        ensureDimension(level);
        long key = chunk.getPos().pack();
        loadedChunks.add(key);
        scanChunk(level, chunk, true);
    }

    public void onChunkUnload(ClientLevel level, LevelChunk chunk) {
        if (chunk == null) return;
        long key = chunk.getPos().pack();
        loadedChunks.remove(key);

        StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
        SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);

        if (storageMod == null || !storageMod.rememberUnloaded.get()) {
            if (storageByChunk.remove(key) != null) {
                clustersDirty = true;
            }
        }
        if (spawnerMod == null || !spawnerMod.rememberUnloaded.get()) {
            spawnerByChunk.remove(key);
        }
        recomputeTotals();
    }

    public void onClientTick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            if (!activeDimensionKey.isEmpty()) {
                activeDimensionKey = "";
                clear();
            }
            return;
        }
        ensureDimension(level);

        scanTickCounter++;
        // Every 10 ticks (0.5s), refresh loaded chunks across full view distance so placed/broken blocks & delayed block-entity packets stay 100% synced
        if (scanTickCounter % 10 == 0) {
            StorageFinderModule storageMod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
            SpawnerFinderModule spawnerMod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);

            int viewDist = Math.max(12, mc.options.renderDistance().get() + 2);
            int radius = Math.min(48, viewDist + 2);

            int centerX = mc.player.chunkPosition().x();
            int centerZ = mc.player.chunkPosition().z();

            Set<Long> currentlyLoaded = new HashSet<>();
            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(centerX + dx, centerZ + dz, ChunkStatus.FULL, false);
                    if (chunk != null) {
                        long key = chunk.getPos().pack();
                        currentlyLoaded.add(key);
                        scanChunk(level, chunk, false);
                    }
                }
            }

            loadedChunks.clear();
            loadedChunks.addAll(currentlyLoaded);

            // Prune unloaded chunks if "Remember Unloaded" is toggled off
            boolean keepStorage = storageMod != null && storageMod.rememberUnloaded.get();
            boolean keepSpawner = spawnerMod != null && spawnerMod.rememberUnloaded.get();
            if (!keepStorage) {
                storageByChunk.keySet().removeIf(k -> !currentlyLoaded.contains(k));
            }
            if (!keepSpawner) {
                spawnerByChunk.keySet().removeIf(k -> !currentlyLoaded.contains(k));
            }
            recomputeTotals();
            if (clustersDirty || scanTickCounter % 20 == 0) {
                rebuildClusters(mc);
            }
        }
    }

    private void scanChunk(ClientLevel level, LevelChunk chunk, boolean fromChunkLoad) {
        long chunkKey = chunk.getPos().pack();
        Collection<BlockEntity> entities = chunk.getBlockEntities().values();

        List<CachedStorage> storages = null;
        List<CachedSpawner> spawners = null;

        for (BlockEntity be : entities) {
            if (be == null || be.isRemoved()) continue;
            BlockPos pos = be.getBlockPos();
            int surfaceY = sampleSurfaceY(chunk, pos);

            if (be instanceof ChestBlockEntity) {
                BlockPos connected = null;
                BlockState state = be.getBlockState();
                if (state.getBlock() instanceof ChestBlock) {
                    DoubleBlockCombiner.BlockType type = ChestBlock.getBlockType(state);
                    if (type != DoubleBlockCombiner.BlockType.SINGLE) {
                        connected = ChestBlock.getConnectedBlockPos(pos, state);
                    }
                }
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), connected != null ? connected.immutable() : null, StorageKind.CHEST, null, surfaceY, chunkKey));
            } else if (be instanceof ShulkerBoxBlockEntity shulker) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.SHULKER, shulker.getColor(), surfaceY, chunkKey));
            } else if (be instanceof DropperBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.DROPPER, null, surfaceY, chunkKey));
            } else if (be instanceof DispenserBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.DISPENSER, null, surfaceY, chunkKey));
            } else if (be instanceof HopperBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.HOPPER, null, surfaceY, chunkKey));
            } else if (be instanceof EnderChestBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.ENDER_CHEST, null, surfaceY, chunkKey));
            } else if (be instanceof BarrelBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.BARREL, null, surfaceY, chunkKey));
            } else if (be instanceof AbstractFurnaceBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.FURNACE, null, surfaceY, chunkKey));
            } else if (be instanceof CrafterBlockEntity) {
                if (storages == null) storages = new ArrayList<>();
                storages.add(new CachedStorage(pos.immutable(), null, StorageKind.CRAFTER, null, surfaceY, chunkKey));
            } else if (be instanceof SpawnerBlockEntity spawnerBe) {
                String mobKey = resolveMobKey(level, spawnerBe, pos);
                String mobLabel = formatMobName(mobKey, false);
                if (spawners == null) spawners = new ArrayList<>();
                CachedSpawner cs = new CachedSpawner(pos.immutable(), false, mobKey, mobLabel, 16.0f, surfaceY, chunkKey);
                spawners.add(cs);
                maybeAlertSpawner(cs);
            } else if (be instanceof TrialSpawnerBlockEntity trialBe) {
                String mobKey = resolveTrialMobKey(level, trialBe);
                String mobLabel = formatMobName(mobKey, true);
                float radius = 14.0f;
                try {
                    radius = Math.max(4.0f, trialBe.getTrialSpawner().getRequiredPlayerRange());
                } catch (Exception ignored) {
                }
                if (spawners == null) spawners = new ArrayList<>();
                CachedSpawner cs = new CachedSpawner(pos.immutable(), true, mobKey, mobLabel, radius, surfaceY, chunkKey);
                spawners.add(cs);
                maybeAlertSpawner(cs);
            }
        }

        if (storages == null || storages.isEmpty()) {
            if (storageByChunk.remove(chunkKey) != null) {
                clustersDirty = true;
            }
        } else {
            List<CachedStorage> prev = storageByChunk.put(chunkKey, storages);
            if (prev == null || prev.size() != storages.size()) {
                clustersDirty = true;
            }
        }

        if (spawners == null || spawners.isEmpty()) {
            spawnerByChunk.remove(chunkKey);
        } else {
            spawnerByChunk.put(chunkKey, spawners);
        }

        if (fromChunkLoad) {
            recomputeTotals();
        }
    }

    private void maybeAlertSpawner(CachedSpawner spawner) {
        SpawnerFinderModule mod = LuminaClient.getInstance().getModuleManager().get(SpawnerFinderModule.class);
        if (mod == null || !mod.isEnabled() || !mod.chatAlerts.get()) return;
        if (spawner.trial() && !mod.trialSpawners.get()) return;
        if (!spawner.trial() && !mod.mobSpawners.get()) return;

        if (!alertedSpawners.add(spawner.pos())) return;

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        int dist = (int) Math.round(mc.player.position().distanceTo(spawner.center()));
        BlockPos p = spawner.pos();
        Component msg = Component.literal("[Lumina] ")
                .withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.literal("Found " + spawner.mobLabel() + " at ")
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ())
                        .withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" (" + dist + "m away)")
                        .withStyle(ChatFormatting.GRAY));
        mc.player.sendSystemMessage(msg);
    }

    private void rebuildClusters(Minecraft mc) {
        clustersDirty = false;
        StorageFinderModule mod = LuminaClient.getInstance().getModuleManager().get(StorageFinderModule.class);
        if (mod == null) {
            cachedClusters = List.of();
            return;
        }
        int minSize = mod.stashMinCount.getInt();
        double radius = 18.0;
        double radiusSq = radius * radius;

        List<CachedStorage> all = new ArrayList<>();
        Set<BlockPos> seenDouble = new HashSet<>();
        for (List<CachedStorage> list : storageByChunk.values()) {
            for (CachedStorage s : list) {
                if (!isStorageAllowed(s, mod)) continue;
                if (s.kind() == StorageKind.CHEST && s.connectedPos() != null) {
                    if (seenDouble.contains(s.pos())) continue;
                    seenDouble.add(s.pos());
                    seenDouble.add(s.connectedPos());
                }
                all.add(s);
            }
        }

        boolean[] visited = new boolean[all.size()];
        List<StashCluster> result = new ArrayList<>();

        for (int i = 0; i < all.size(); i++) {
            if (visited[i]) continue;
            List<CachedStorage> group = new ArrayList<>();
            List<Integer> queue = new ArrayList<>();
            queue.add(i);
            visited[i] = true;

            for (int q = 0; q < queue.size(); q++) {
                CachedStorage cur = all.get(queue.get(q));
                group.add(cur);
                Vec3 cPos = cur.center();
                for (int j = 0; j < all.size(); j++) {
                    if (visited[j]) continue;
                    if (cPos.distanceToSqr(all.get(j).center()) <= radiusSq) {
                        visited[j] = true;
                        queue.add(j);
                    }
                }
            }

            if (group.size() >= minSize) {
                double sx = 0, sy = 0, sz = 0;
                int maxSurfaceY = Integer.MIN_VALUE;
                int chests = 0, shulkers = 0, droppers = 0;
                for (CachedStorage item : group) {
                    Vec3 c = item.center();
                    sx += c.x;
                    sy += c.y;
                    sz += c.z;
                    if (item.surfaceY() > maxSurfaceY) maxSurfaceY = item.surfaceY();
                    if (item.kind() == StorageKind.CHEST) chests++;
                    else if (item.kind() == StorageKind.SHULKER) shulkers++;
                    else if (item.kind() == StorageKind.DROPPER) droppers++;
                }
                Vec3 avg = new Vec3(sx / group.size(), sy / group.size(), sz / group.size());
                BlockPos anchor = BlockPos.containing(avg);
                int clusterSurfaceY = maxSurfaceY == Integer.MIN_VALUE ? anchor.getY() + 1 : maxSurfaceY;
                StashCluster cluster = new StashCluster(avg, anchor, clusterSurfaceY, group.size(), chests, shulkers, droppers);
                result.add(cluster);

                if (mod.isEnabled() && mod.stashAlerts.get() && mc.player != null) {
                    long regionKey = ChunkPos.pack(anchor.getX() >> 5, anchor.getZ() >> 5);
                    if (alertedStashRegions.add(regionKey)) {
                        int dist = (int) Math.round(mc.player.position().distanceTo(avg));
                        Component msg = Component.literal("[Lumina] ")
                                .withStyle(ChatFormatting.LIGHT_PURPLE)
                                .append(Component.literal("Found Storage Stash (" + group.size() + " blocks) at ")
                                        .withStyle(ChatFormatting.GOLD))
                                .append(Component.literal(anchor.getX() + ", " + anchor.getY() + ", " + anchor.getZ())
                                        .withStyle(ChatFormatting.AQUA))
                                .append(Component.literal(" (" + dist + "m away)")
                                        .withStyle(ChatFormatting.GRAY));
                        mc.player.sendSystemMessage(msg);
                    }
                }
            }
        }

        cachedClusters = result;
    }

    private void recomputeTotals() {
        int sCount = 0;
        for (List<CachedStorage> list : storageByChunk.values()) {
            sCount += list.size();
        }
        int spCount = 0;
        for (List<CachedSpawner> list : spawnerByChunk.values()) {
            spCount += list.size();
        }
        totalStorageCount = sCount;
        totalSpawnerCount = spCount;
    }

    public boolean isChunkLoaded(long chunkKey) {
        return loadedChunks.contains(chunkKey);
    }

    public Collection<List<CachedStorage>> getAllStorageChunks() {
        return storageByChunk.values();
    }

    public Collection<List<CachedSpawner>> getAllSpawnerChunks() {
        return spawnerByChunk.values();
    }

    public List<StashCluster> getStashClusters() {
        return cachedClusters;
    }

    public int getTotalStorageCount() {
        return totalStorageCount;
    }

    public int getTotalSpawnerCount() {
        return totalSpawnerCount;
    }

    public CachedStorage findNearestStorage(Vec3 origin, StorageFinderModule mod) {
        CachedStorage best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (List<CachedStorage> list : storageByChunk.values()) {
            for (CachedStorage s : list) {
                if (mod != null && !isStorageAllowed(s, mod)) continue;
                double d = origin.distanceToSqr(s.center());
                if (d < bestDistSq) {
                    bestDistSq = d;
                    best = s;
                }
            }
        }
        return best;
    }

    private static boolean isStorageAllowed(CachedStorage s, StorageFinderModule mod) {
        if (!mod.isKindEnabled(s.kind())) return false;
        if (mod.onlyUnderground.get() && s.depthBelowSurface() < mod.minUndergroundDepth.getInt()) {
            return false;
        }
        return true;
    }

    public CachedSpawner findNearestSpawner(Vec3 origin, SpawnerFinderModule mod) {
        CachedSpawner best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (List<CachedSpawner> list : spawnerByChunk.values()) {
            for (CachedSpawner s : list) {
                if (mod != null) {
                    if (s.trial() && !mod.trialSpawners.get()) continue;
                    if (!s.trial() && !mod.mobSpawners.get()) continue;
                }
                double d = origin.distanceToSqr(s.center());
                if (d < bestDistSq) {
                    bestDistSq = d;
                    best = s;
                }
            }
        }
        return best;
    }

    public StashCluster findNearestStash(Vec3 origin) {
        StashCluster best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (StashCluster c : cachedClusters) {
            double d = origin.distanceToSqr(c.center());
            if (d < bestDistSq) {
                bestDistSq = d;
                best = c;
            }
        }
        return best;
    }

    private static String resolveMobKey(ClientLevel level, SpawnerBlockEntity spawnerBe, BlockPos pos) {
        try {
            Entity entity = spawnerBe.getSpawner().getOrCreateDisplayEntity(level, pos);
            if (entity != null) {
                Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                if (id != null) return id.getPath();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String resolveTrialMobKey(ClientLevel level, TrialSpawnerBlockEntity trialBe) {
        try {
            Entity entity = trialBe.getTrialSpawner().getStateData()
                    .getOrCreateDisplayEntity(trialBe.getTrialSpawner(), level, trialBe.getState());
            if (entity != null) {
                Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
                if (id != null) return id.getPath();
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String formatMobName(String mobKey, boolean trial) {
        String base = trial ? "Trial Spawner" : "Spawner";
        if (mobKey == null || mobKey.isEmpty()) return base;
        String[] parts = mobKey.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb + " " + base;
    }

    private static int sampleSurfaceY(LevelChunk chunk, BlockPos pos) {
        try {
            int h = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX() & 15, pos.getZ() & 15);
            return Math.max(pos.getY() + 1, h + 1);
        } catch (Exception ignored) {
            return pos.getY() + 1;
        }
    }
}
