package com.lumina.client.world;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.BaseFinderModule;
import com.lumina.client.module.impl.BaseFinderModule.ConfidenceTier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BrewingStandBlockEntity;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.entity.ConduitBlockEntity;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.level.block.entity.DropperBlockEntity;
import net.minecraft.world.level.block.entity.EnchantingTableBlockEntity;
import net.minecraft.world.level.block.entity.EnderChestBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.entity.ShulkerBoxBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.block.entity.TrialSpawnerBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public class BaseDetector {
    private static final double CLUSTER_RADIUS = 24.0;
    private static final double CLUSTER_RADIUS_SQ = CLUSTER_RADIUS * CLUSTER_RADIUS;

    private static final Predicate<BlockState> PLAYER_SIGNATURE_PREDICATE = BaseDetector::isPlayerSignatureBlock;

    public record Clue(
            BlockPos pos,
            String label,
            int score,
            boolean playerExclusive,
            int surfaceY,
            long chunkKey
    ) {
        public int depthBelowSurface() {
            return Math.max(0, surfaceY - pos.getY());
        }
    }

    public record SuspectedBase(
            Vec3 center,
            BlockPos anchor,
            AABB footprint,
            int surfaceY,
            int depth,
            int score,
            ConfidenceTier tier,
            int clueCount,
            String evidenceSummary,
            boolean loaded
    ) {
    }

    private final Map<Long, List<Clue>> cluesByChunk = new ConcurrentHashMap<>();
    private final Map<Long, List<BlockPos>> naturalAnchorsByChunk = new ConcurrentHashMap<>();
    private final Set<Long> loadedChunks = ConcurrentHashMap.newKeySet();
    private final Set<Long> deepScannedChunks = ConcurrentHashMap.newKeySet();
    private final Set<Long> alertedRegions = ConcurrentHashMap.newKeySet();

    private volatile String activeDimensionKey = "";
    private volatile List<SuspectedBase> suspectedBases = List.of();
    private volatile boolean dirty = true;
    private int tickCounter = 0;

    public void clear() {
        cluesByChunk.clear();
        naturalAnchorsByChunk.clear();
        loadedChunks.clear();
        deepScannedChunks.clear();
        alertedRegions.clear();
        suspectedBases = List.of();
        dirty = true;
    }

    public void ensureDimension(ClientLevel level) {
        if (level == null) {
            if (!activeDimensionKey.isEmpty()) {
                activeDimensionKey = "";
                clear();
            }
            return;
        }
        String dim = level.dimension().identifier().toString();
        if (!dim.equals(activeDimensionKey)) {
            activeDimensionKey = dim;
            clear();
        }
    }

    public void onChunkLoad(ClientLevel level, LevelChunk chunk) {
        if (level == null || chunk == null) return;
        ensureDimension(level);
        long key = chunk.getPos().pack();
        loadedChunks.add(key);
        BaseFinderModule mod = LuminaClient.getInstance().getModuleManager().get(BaseFinderModule.class);
        boolean doDeep = mod == null || mod.deepBlockScan.get();
        scanChunk(level, chunk, doDeep);
    }

    public void onChunkUnload(ClientLevel level, LevelChunk chunk) {
        if (chunk == null) return;
        long key = chunk.getPos().pack();
        loadedChunks.remove(key);
        deepScannedChunks.remove(key);

        BaseFinderModule mod = LuminaClient.getInstance().getModuleManager().get(BaseFinderModule.class);
        if (mod == null || !mod.rememberUnloaded.get()) {
            if (cluesByChunk.remove(key) != null) {
                dirty = true;
            }
            naturalAnchorsByChunk.remove(key);
        }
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

        BaseFinderModule mod = LuminaClient.getInstance().getModuleManager().get(BaseFinderModule.class);
        if (mod == null) return;

        tickCounter++;
        // Every 15 ticks (0.75s), sync loaded chunks & deep-scan any newly visible chunks incrementally
        if (tickCounter % 15 == 0) {
            int viewDist = Math.max(10, mc.options.renderDistance().get() + 2);
            int radius = Math.min(44, viewDist + 1);
            int cx = mc.player.chunkPosition().x();
            int cz = mc.player.chunkPosition().z();
            boolean deepEnabled = mod.deepBlockScan.get();

            Set<Long> activeNow = new HashSet<>();
            int deepBudget = 24; // cap deep palette scans per sync tick for buttery FPS

            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    long key = chunk.getPos().pack();
                    activeNow.add(key);

                    boolean needDeep = deepEnabled && !deepScannedChunks.contains(key) && deepBudget > 0;
                    if (needDeep) {
                        deepBudget--;
                    }
                    // Rescan block entities (fast) + deep scan if not yet done
                    scanChunk(level, chunk, needDeep || (deepEnabled && deepScannedChunks.contains(key) && tickCounter % 90 == 0));
                }
            }

            loadedChunks.clear();
            loadedChunks.addAll(activeNow);

            if (!mod.rememberUnloaded.get()) {
                if (cluesByChunk.keySet().removeIf(k -> !activeNow.contains(k))) {
                    dirty = true;
                }
                naturalAnchorsByChunk.keySet().removeIf(k -> !activeNow.contains(k));
            }
        }

        if (dirty || tickCounter % 20 == 0) {
            rebuildSuspectedBases(mc, mod);
        }
    }

    private void scanChunk(ClientLevel level, LevelChunk chunk, boolean runDeepScan) {
        long chunkKey = chunk.getPos().pack();
        List<Clue> clues = new ArrayList<>();
        List<BlockPos> naturalAnchors = null;
        Set<BlockPos> recordedPositions = new HashSet<>();

        // 1. Block Entity clues (fast O(blockEntities))
        for (BlockEntity be : chunk.getBlockEntities().values()) {
            if (be == null || be.isRemoved()) continue;
            BlockPos pos = be.getBlockPos();

            if (be instanceof SpawnerBlockEntity || be instanceof TrialSpawnerBlockEntity) {
                if (naturalAnchors == null) naturalAnchors = new ArrayList<>();
                naturalAnchors.add(pos.immutable());
                continue;
            }

            Clue beClue = classifyBlockEntity(be, chunk, pos, chunkKey);
            if (beClue != null) {
                clues.add(beClue);
                recordedPositions.add(pos);
            }
        }

        // 2. Fast Palette-Filtered Deep Block Scan for non-BlockEntity player blocks (Beds, Crafting Tables, Anvils, Portals, Pistons, Observers, Farmland, Workstations)
        if (runDeepScan) {
            deepScannedChunks.add(chunkKey);
            LevelChunkSection[] sections = chunk.getSections();
            int minSectionY = level.getMinY() >> 4;
            int chunkMinX = chunk.getPos().getMinBlockX();
            int chunkMinZ = chunk.getPos().getMinBlockZ();

            for (int si = 0; si < sections.length; si++) {
                LevelChunkSection section = sections[si];
                if (section == null || section.hasOnlyAir()) continue;
                // O(1) palette pre-check: skips 99.5% of underground stone sections instantly!
                if (!section.maybeHas(PLAYER_SIGNATURE_PREDICATE)) continue;

                int sectionBaseY = (minSectionY + si) << 4;
                for (int y = 0; y < 16; y++) {
                    int wy = sectionBaseY + y;
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = section.getBlockState(x, y, z);
                            if (!isPlayerSignatureBlock(state)) continue;

                            int wx = chunkMinX + x;
                            int wz = chunkMinZ + z;
                            int surfaceY = sampleSurfaceY(chunk, wx, wy, wz);
                            // Only record if below surface
                            if (surfaceY - wy < 3) continue;

                            BlockPos pos = new BlockPos(wx, wy, wz);
                            if (recordedPositions.contains(pos)) continue;

                            Clue blockClue = classifySignatureBlock(state, pos, surfaceY, chunkKey);
                            if (blockClue != null) {
                                clues.add(blockClue);
                                recordedPositions.add(pos);
                            }
                        }
                    }
                }
            }
        } else if (deepScannedChunks.contains(chunkKey)) {
            // Preserve previously found non-BE deep clues in this chunk until next periodic deep refresh
            List<Clue> prev = cluesByChunk.get(chunkKey);
            if (prev != null) {
                for (Clue old : prev) {
                    if (!recordedPositions.contains(old.pos())) {
                        clues.add(old);
                        recordedPositions.add(old.pos());
                    }
                }
            }
        }

        if (naturalAnchors == null || naturalAnchors.isEmpty()) {
            naturalAnchorsByChunk.remove(chunkKey);
        } else {
            naturalAnchorsByChunk.put(chunkKey, naturalAnchors);
        }

        if (clues.isEmpty()) {
            if (cluesByChunk.remove(chunkKey) != null) {
                dirty = true;
            }
        } else {
            List<Clue> prev = cluesByChunk.put(chunkKey, clues);
            if (prev == null || prev.size() != clues.size()) {
                dirty = true;
            }
        }
    }

    private void rebuildSuspectedBases(Minecraft mc, BaseFinderModule mod) {
        dirty = false;
        int minDepth = mod.minDepthBelowSurface.getInt();
        boolean limitY = mod.onlyBelowMaxY.get();
        int maxYLimit = mod.maxYLevel.getInt();
        boolean filterNatural = mod.filterNaturalStructures.get();
        boolean keepUnloaded = mod.rememberUnloaded.get();
        int minRequiredScore = mod.minConfidence.get().minScore;

        // Gather all natural structure anchors (spawners / trial spawners) for dungeon filtering
        List<BlockPos> allNaturalAnchors = filterNatural ? new ArrayList<>() : List.of();
        if (filterNatural) {
            for (List<BlockPos> list : naturalAnchorsByChunk.values()) {
                allNaturalAnchors.addAll(list);
            }
        }

        // Gather eligible underground clues
        List<Clue> undergroundClues = new ArrayList<>();
        for (Map.Entry<Long, List<Clue>> entry : cluesByChunk.entrySet()) {
            boolean isLoaded = loadedChunks.contains(entry.getKey());
            if (!isLoaded && !keepUnloaded) continue;

            for (Clue clue : entry.getValue()) {
                if (limitY && clue.pos().getY() >= maxYLimit) continue;
                if (clue.depthBelowSurface() < minDepth) continue;
                undergroundClues.add(clue);
            }
        }

        if (undergroundClues.isEmpty()) {
            suspectedBases = List.of();
            mod.setDetectedBaseCount(0);
            return;
        }

        boolean[] visited = new boolean[undergroundClues.size()];
        List<SuspectedBase> results = new ArrayList<>();

        for (int i = 0; i < undergroundClues.size(); i++) {
            if (visited[i]) continue;

            List<Clue> cluster = new ArrayList<>();
            List<Integer> queue = new ArrayList<>();
            queue.add(i);
            visited[i] = true;

            for (int q = 0; q < queue.size(); q++) {
                Clue cur = undergroundClues.get(queue.get(q));
                cluster.add(cur);
                BlockPos cp = cur.pos();
                for (int j = 0; j < undergroundClues.size(); j++) {
                    if (visited[j]) continue;
                    BlockPos op = undergroundClues.get(j).pos();
                    double dx = cp.getX() - op.getX();
                    double dy = cp.getY() - op.getY();
                    double dz = cp.getZ() - op.getZ();
                    if (dx * dx + dy * dy + dz * dz <= CLUSTER_RADIUS_SQ) {
                        visited[j] = true;
                        queue.add(j);
                    }
                }
            }

            // Score the cluster
            int totalScore = 0;
            boolean hasPlayerExclusive = false;
            boolean anyLoaded = false;

            double sumX = 0, sumY = 0, sumZ = 0;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            int maxSurfaceY = Integer.MIN_VALUE;

            Map<String, Integer> counts = new LinkedHashMap<>();

            for (Clue c : cluster) {
                if (c.playerExclusive()) hasPlayerExclusive = true;
                if (loadedChunks.contains(c.chunkKey())) anyLoaded = true;

                int weight = c.score();
                if (filterNatural && !c.playerExclusive() && isNearNaturalAnchor(c.pos(), allNaturalAnchors)) {
                    weight = 0;
                }
                totalScore += weight;

                BlockPos p = c.pos();
                sumX += p.getX() + 0.5;
                sumY += p.getY() + 0.5;
                sumZ += p.getZ() + 0.5;

                if (p.getX() < minX) minX = p.getX();
                if (p.getY() < minY) minY = p.getY();
                if (p.getZ() < minZ) minZ = p.getZ();
                if (p.getX() > maxX) maxX = p.getX();
                if (p.getY() > maxY) maxY = p.getY();
                if (p.getZ() > maxZ) maxZ = p.getZ();
                if (c.surfaceY() > maxSurfaceY) maxSurfaceY = c.surfaceY();

                if (weight > 0) {
                    counts.merge(c.label(), 1, Integer::sum);
                }
            }

            // Diversity bonus: multiple distinct clue types in the same underground room strongly indicate a base!
            if (counts.size() >= 3) {
                totalScore += 5;
            } else if (counts.size() == 2) {
                totalScore += 2;
            }

            // If filtering natural structures and ONLY natural-compatible clues exist (e.g. 1-2 dungeon chests), require stronger evidence
            if (filterNatural && !hasPlayerExclusive && totalScore < 6) {
                continue;
            }

            if (totalScore < minRequiredScore) {
                continue;
            }

            Vec3 center = new Vec3(sumX / cluster.size(), sumY / cluster.size(), sumZ / cluster.size());
            BlockPos anchor = BlockPos.containing(center);
            if (limitY && anchor.getY() >= maxYLimit) continue;
            int surfY = maxSurfaceY == Integer.MIN_VALUE ? anchor.getY() + minDepth : maxSurfaceY;
            int depth = Math.max(0, surfY - anchor.getY());
            if (depth < minDepth) continue;

            AABB footprint = new AABB(minX - 0.5, minY - 0.5, minZ - 0.5, maxX + 1.5, maxY + 1.5, maxZ + 1.5);
            ConfidenceTier tier = ConfidenceTier.fromScore(totalScore);
            String summary = buildEvidenceSummary(counts);

            SuspectedBase base = new SuspectedBase(center, anchor, footprint, surfY, depth, totalScore, tier, cluster.size(), summary, anyLoaded);
            results.add(base);

            maybeSendAlert(mc, mod, base);
        }

        suspectedBases = results;
        mod.setDetectedBaseCount(results.size());
    }

    private void maybeSendAlert(Minecraft mc, BaseFinderModule mod, SuspectedBase base) {
        if (!mod.isEnabled() || !mod.chatAlerts.get() || mc.player == null) return;
        long regionKey = ChunkPos.pack(base.anchor().getX() >> 5, base.anchor().getZ() >> 5);
        if (!alertedRegions.add(regionKey)) return;

        int dist = (int) Math.round(mc.player.position().distanceTo(base.center()));
        BlockPos p = base.anchor();
        ChatFormatting tierColor = switch (base.tier()) {
            case CONFIRMED -> ChatFormatting.LIGHT_PURPLE;
            case LIKELY -> ChatFormatting.GOLD;
            case POSSIBLE -> ChatFormatting.YELLOW;
        };

        Component msg = Component.literal("[Lumina BaseFinder] ")
                .withStyle(tierColor)
                .append(Component.literal(base.tier().label.toUpperCase() + " Underground Base (" + base.depth() + "m deep) at ")
                        .withStyle(ChatFormatting.WHITE))
                .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ())
                        .withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" (" + dist + "m away) — " + base.evidenceSummary())
                        .withStyle(ChatFormatting.GRAY));
        mc.player.sendSystemMessage(msg);
    }

    public List<SuspectedBase> getSuspectedBases() {
        return suspectedBases;
    }

    public SuspectedBase findNearestBase(Vec3 origin) {
        SuspectedBase best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (SuspectedBase b : suspectedBases) {
            double d = origin.distanceToSqr(b.center());
            if (d < bestDistSq) {
                bestDistSq = d;
                best = b;
            }
        }
        return best;
    }

    private static boolean isNearNaturalAnchor(BlockPos pos, List<BlockPos> anchors) {
        for (BlockPos anchor : anchors) {
            double dx = pos.getX() - anchor.getX();
            double dy = pos.getY() - anchor.getY();
            double dz = pos.getZ() - anchor.getZ();
            if (dx * dx + dy * dy + dz * dz <= 22.0 * 22.0) {
                return true;
            }
        }
        return false;
    }

    private static String buildEvidenceSummary(Map<String, Integer> counts) {
        List<Map.Entry<String, Integer>> sorted = new ArrayList<>(counts.entrySet());
        sorted.sort(Comparator.comparingInt(Map.Entry<String, Integer>::getValue).reversed());

        StringBuilder sb = new StringBuilder();
        int shown = Math.min(3, sorted.size());
        for (int i = 0; i < shown; i++) {
            Map.Entry<String, Integer> e = sorted.get(i);
            if (i > 0) sb.append(", ");
            sb.append(e.getKey());
            if (e.getValue() > 1) {
                sb.append(" x").append(e.getValue());
            }
        }
        if (sorted.size() > shown) {
            sb.append(" +").append(sorted.size() - shown);
        }
        return sb.toString();
    }

    private static Clue classifyBlockEntity(BlockEntity be, LevelChunk chunk, BlockPos pos, long chunkKey) {
        int surfaceY = sampleSurfaceY(chunk, pos.getX(), pos.getY(), pos.getZ());
        if (surfaceY - pos.getY() < 3) return null;

        if (be instanceof BeaconBlockEntity) {
            return new Clue(pos.immutable(), "Beacon", 12, true, surfaceY, chunkKey);
        }
        if (be instanceof ShulkerBoxBlockEntity) {
            return new Clue(pos.immutable(), "Shulker", 7, true, surfaceY, chunkKey);
        }
        if (be instanceof EnchantingTableBlockEntity) {
            return new Clue(pos.immutable(), "Enchanting", 9, true, surfaceY, chunkKey);
        }
        if (be instanceof EnderChestBlockEntity) {
            return new Clue(pos.immutable(), "Ender Chest", 8, true, surfaceY, chunkKey);
        }
        if (be instanceof ConduitBlockEntity) {
            return new Clue(pos.immutable(), "Conduit", 8, true, surfaceY, chunkKey);
        }
        if (be instanceof CrafterBlockEntity) {
            return new Clue(pos.immutable(), "Crafter", 6, true, surfaceY, chunkKey);
        }
        if (be instanceof JukeboxBlockEntity) {
            return new Clue(pos.immutable(), "Jukebox", 6, true, surfaceY, chunkKey);
        }
        if (be instanceof ChiseledBookShelfBlockEntity) {
            return new Clue(pos.immutable(), "Bookshelf", 5, true, surfaceY, chunkKey);
        }
        if (be instanceof BrewingStandBlockEntity) {
            return new Clue(pos.immutable(), "Brewing", 5, true, surfaceY, chunkKey);
        }
        if (be instanceof ComparatorBlockEntity) {
            return new Clue(pos.immutable(), "Redstone", 5, true, surfaceY, chunkKey);
        }
        if (be instanceof HopperBlockEntity) {
            return new Clue(pos.immutable(), "Hopper", 4, true, surfaceY, chunkKey);
        }
        if (be instanceof AbstractFurnaceBlockEntity) {
            return new Clue(pos.immutable(), "Furnace", 4, true, surfaceY, chunkKey);
        }
        if (be instanceof SignBlockEntity) {
            return new Clue(pos.immutable(), "Sign", 4, true, surfaceY, chunkKey);
        }
        if (be instanceof CampfireBlockEntity) {
            return new Clue(pos.immutable(), "Campfire", 3, true, surfaceY, chunkKey);
        }
        if (be instanceof DropperBlockEntity) {
            return new Clue(pos.immutable(), "Dropper", 3, false, surfaceY, chunkKey);
        }
        if (be instanceof DispenserBlockEntity) {
            return new Clue(pos.immutable(), "Dispenser", 3, false, surfaceY, chunkKey);
        }
        if (be instanceof BarrelBlockEntity) {
            return new Clue(pos.immutable(), "Barrel", 3, false, surfaceY, chunkKey);
        }
        if (be instanceof ChestBlockEntity) {
            return new Clue(pos.immutable(), "Chest", 2, false, surfaceY, chunkKey);
        }
        return null;
    }

    private static boolean isPlayerSignatureBlock(BlockState state) {
        Block b = state.getBlock();
        return b == Blocks.CRAFTING_TABLE
                || b == Blocks.GRINDSTONE
                || b == Blocks.SMITHING_TABLE
                || b == Blocks.STONECUTTER
                || b == Blocks.LOOM
                || b == Blocks.CARTOGRAPHY_TABLE
                || b == Blocks.FLETCHING_TABLE
                || b == Blocks.RESPAWN_ANCHOR
                || b == Blocks.LODESTONE
                || b == Blocks.PISTON
                || b == Blocks.STICKY_PISTON
                || b == Blocks.OBSERVER
                || b == Blocks.REDSTONE_LAMP
                || b == Blocks.FARMLAND
                || b == Blocks.NETHER_WART
                || b instanceof AnvilBlock
                || b instanceof BedBlock
                || b instanceof NetherPortalBlock;
    }

    private static Clue classifySignatureBlock(BlockState state, BlockPos pos, int surfaceY, long chunkKey) {
        Block b = state.getBlock();
        if (b instanceof NetherPortalBlock) {
            return new Clue(pos, "Portal", 10, true, surfaceY, chunkKey);
        }
        if (b == Blocks.RESPAWN_ANCHOR || b == Blocks.LODESTONE) {
            return new Clue(pos, "Anchor", 9, true, surfaceY, chunkKey);
        }
        if (b instanceof AnvilBlock) {
            return new Clue(pos, "Anvil", 7, true, surfaceY, chunkKey);
        }
        if (b instanceof BedBlock) {
            return new Clue(pos, "Bed", 6, true, surfaceY, chunkKey);
        }
        if (b == Blocks.CRAFTING_TABLE) {
            return new Clue(pos, "Crafting", 4, true, surfaceY, chunkKey);
        }
        if (b == Blocks.GRINDSTONE || b == Blocks.SMITHING_TABLE || b == Blocks.STONECUTTER
                || b == Blocks.LOOM || b == Blocks.CARTOGRAPHY_TABLE || b == Blocks.FLETCHING_TABLE) {
            return new Clue(pos, "Workstation", 5, true, surfaceY, chunkKey);
        }
        if (b == Blocks.PISTON || b == Blocks.STICKY_PISTON || b == Blocks.OBSERVER || b == Blocks.REDSTONE_LAMP) {
            return new Clue(pos, "Redstone", 4, true, surfaceY, chunkKey);
        }
        if (b == Blocks.FARMLAND || b == Blocks.NETHER_WART) {
            return new Clue(pos, "Farm", 3, true, surfaceY, chunkKey);
        }
        return null;
    }

    private static int sampleSurfaceY(LevelChunk chunk, int wx, int wy, int wz) {
        try {
            int h = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING, wx & 15, wz & 15);
            return Math.max(wy + 1, h + 1);
        } catch (Exception ignored) {
            return wy + 1;
        }
    }
}
