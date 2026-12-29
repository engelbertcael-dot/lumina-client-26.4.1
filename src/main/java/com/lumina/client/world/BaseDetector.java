package com.lumina.client.world;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.BaseFinderModule;
import com.lumina.client.module.impl.BaseFinderModule.BaseStatus;
import com.lumina.client.module.impl.BaseFinderModule.ConfidenceTier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.DoubleBlockCombiner;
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

    private static final Predicate<BlockState> DEEP_SCAN_PREDICATE = BaseDetector::isDeepScanInteresting;
    private static final Predicate<BlockState> AMETHYST_PREDICATE = s -> s.is(Blocks.BUDDING_AMETHYST);
    private static final Predicate<BlockState> OVERGROWTH_PREDICATE = s -> s.is(Blocks.KELP_PLANT) || s.is(Blocks.CAVE_VINES_PLANT);

    public enum ClueOrigin {
        STORAGE,
        ENDER_CHEST,
        BLAST_SURVIVOR,
        WORKSTATION,
        LIGHTING,
        NATURAL_GROWTH
    }

    public enum BlockHighlightKind {
        CHEST(0xF5A623),
        SHULKER(0xC06CFF),
        DROPPER(0x38BDF8),
        BARREL(0xD97706),
        ENDER_CHEST(0x10B981),
        HOPPER(0x94A3B8),
        FURNACE(0xFB7185),
        WORKSTATION(0x60A5FA);

        public final int defaultRgb;

        BlockHighlightKind(int defaultRgb) {
            this.defaultRgb = defaultRgb;
        }
    }

    public record BaseBlockOutline(AABB box, BlockHighlightKind kind) {
    }

    public record Clue(
            BlockPos pos,
            BlockPos connectedPos,
            String label,
            int score,
            boolean playerExclusive,
            ClueOrigin origin,
            BlockHighlightKind highlightKind,
            boolean needsFloorSupport,
            int surfaceY,
            long chunkKey
    ) {
        public int depthBelowSurface() {
            return Math.max(0, surfaceY - pos.getY());
        }
    }

    public record GriefReport(BaseStatus status, String reason) {
    }

    public record SuspectedBase(
            Vec3 center,
            BlockPos anchor,
            AABB footprint,
            List<BaseBlockOutline> storageOutlines,
            int surfaceY,
            int depth,
            int score,
            ConfidenceTier tier,
            BaseStatus status,
            String statusReason,
            int clueCount,
            String evidenceSummary,
            boolean loaded
    ) {
    }

    private final Map<Long, List<Clue>> cluesByChunk = new ConcurrentHashMap<>();
    private final Map<Long, List<BlockPos>> naturalAnchorsByChunk = new ConcurrentHashMap<>();
    private final Map<Long, GriefReport> cachedGriefByRegion = new ConcurrentHashMap<>();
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
        cachedGriefByRegion.clear();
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
        boolean doDeep = mod == null || mod.deepBlockScan.get() || mod.detectNaturalGrowth.get() || mod.detectLighting.get();
        scanChunk(level, chunk, doDeep, mod);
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
        // Fast full view-distance sync (up to 64 chunk radius) so far-edge bases get detected immediately
        if (tickCounter % 12 == 0) {
            int viewDist = Math.max(12, mc.options.renderDistance().get() + 4);
            int radius = Math.min(64, viewDist);
            int cx = mc.player.chunkPosition().x();
            int cz = mc.player.chunkPosition().z();
            boolean deepEnabled = mod.deepBlockScan.get() || mod.detectNaturalGrowth.get() || mod.detectLighting.get();

            Set<Long> activeNow = new HashSet<>();
            int deepBudget = 48;

            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    long key = chunk.getPos().pack();
                    activeNow.add(key);

                    boolean needDeep = deepEnabled && !deepScannedChunks.contains(key) && deepBudget > 0;
                    if (needDeep) deepBudget--;
                    scanChunk(level, chunk, needDeep || (deepEnabled && deepScannedChunks.contains(key) && tickCounter % 96 == 0), mod);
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

        if (dirty || tickCounter % 18 == 0) {
            rebuildSuspectedBases(mc, mod);
        }
    }

    private void scanChunk(ClientLevel level, LevelChunk chunk, boolean runDeepScan, BaseFinderModule mod) {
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

        // 2. Fast Palette-Filtered Deep Block Scan + Natural Growth Analyzer
        if (runDeepScan) {
            deepScannedChunks.add(chunkKey);
            LevelChunkSection[] sections = chunk.getSections();
            int minSectionY = level.getMinY() >> 4;
            int chunkMinX = chunk.getPos().getMinBlockX();
            int chunkMinZ = chunk.getPos().getMinBlockZ();

            boolean checkWorkstations = mod == null || mod.deepBlockScan.get();
            boolean checkNatural = mod == null || mod.detectNaturalGrowth.get();
            boolean checkLighting = mod == null || mod.detectLighting.get();
            int minAmethystPct = mod != null ? mod.amethystMaturityPct.getInt() : 65;

            int amethystBuddingCount = 0;
            int amethystClusters = 0;
            int amethystLarge = 0;
            int amethystMedium = 0;
            int amethystSmall = 0;
            int amethystAirFaces = 0;
            double ameSumX = 0, ameSumY = 0, ameSumZ = 0;

            int kelpBlocks = 0;
            int caveVineBlocks = 0;
            BlockPos kelpSample = null;
            BlockPos vineSample = null;

            for (int si = 0; si < sections.length; si++) {
                LevelChunkSection section = sections[si];
                if (section == null || section.hasOnlyAir()) continue;

                int sectionBaseY = (minSectionY + si) << 4;

                boolean hasDeepBlocks = (checkWorkstations || checkLighting) && section.maybeHas(DEEP_SCAN_PREDICATE);
                boolean hasAmethyst = checkNatural && section.maybeHas(AMETHYST_PREDICATE);
                boolean hasOvergrowth = checkNatural && section.maybeHas(OVERGROWTH_PREDICATE);

                if (!hasDeepBlocks && !hasAmethyst && !hasOvergrowth) continue;

                for (int y = 0; y < 16; y++) {
                    int wy = sectionBaseY + y;
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            BlockState state = section.getBlockState(x, y, z);
                            if (state.isAir()) continue;
                            Block b = state.getBlock();
                            int wx = chunkMinX + x;
                            int wz = chunkMinZ + z;

                            if (hasAmethyst && b == Blocks.BUDDING_AMETHYST) {
                                int surfaceY = sampleSurfaceY(chunk, wx, wy, wz);
                                if (surfaceY - wy >= 4) {
                                    amethystBuddingCount++;
                                    ameSumX += wx + 0.5;
                                    ameSumY += wy + 0.5;
                                    ameSumZ += wz + 0.5;
                                    BlockPos bp = new BlockPos(wx, wy, wz);
                                    for (Direction dir : Direction.values()) {
                                        Block adj = level.getBlockState(bp.relative(dir)).getBlock();
                                        if (adj == Blocks.AMETHYST_CLUSTER) amethystClusters++;
                                        else if (adj == Blocks.LARGE_AMETHYST_BUD) amethystLarge++;
                                        else if (adj == Blocks.MEDIUM_AMETHYST_BUD) amethystMedium++;
                                        else if (adj == Blocks.SMALL_AMETHYST_BUD) amethystSmall++;
                                        else if (adj == Blocks.AIR || adj == Blocks.CAVE_AIR) amethystAirFaces++;
                                    }
                                }
                                continue;
                            }

                            if (hasOvergrowth) {
                                if (b == Blocks.KELP_PLANT && wy < 40) {
                                    kelpBlocks++;
                                    if (kelpSample == null) kelpSample = new BlockPos(wx, wy, wz);
                                    continue;
                                }
                                if (b == Blocks.CAVE_VINES_PLANT && wy < 40) {
                                    caveVineBlocks++;
                                    if (vineSample == null) vineSample = new BlockPos(wx, wy, wz);
                                    continue;
                                }
                            }

                            if (hasDeepBlocks && isDeepScanInteresting(state)) {
                                int surfaceY = sampleSurfaceY(chunk, wx, wy, wz);
                                if (surfaceY - wy < 3) continue;
                                BlockPos pos = new BlockPos(wx, wy, wz);
                                if (recordedPositions.contains(pos)) continue;

                                Clue blockClue = classifyDeepBlock(state, pos, surfaceY, chunkKey, checkWorkstations, checkLighting);
                                if (blockClue != null) {
                                    clues.add(blockClue);
                                    recordedPositions.add(pos);
                                }
                            }
                        }
                    }
                }
            }

            if (checkNatural && amethystBuddingCount >= 3) {
                int totalExposed = amethystClusters + amethystLarge + amethystMedium + amethystSmall + amethystAirFaces;
                if (totalExposed >= 6) {
                    double weightedMature = amethystClusters + (amethystLarge * 0.5);
                    int maturityPct = (int) Math.round((weightedMature / totalExposed) * 100.0);
                    if ((amethystClusters >= 5 && maturityPct >= minAmethystPct) || amethystClusters >= 12) {
                        BlockPos geoPos = BlockPos.containing(ameSumX / amethystBuddingCount, ameSumY / amethystBuddingCount, ameSumZ / amethystBuddingCount);
                        int surfY = sampleSurfaceY(chunk, geoPos.getX(), geoPos.getY(), geoPos.getZ());
                        int score = maturityPct >= 80 ? 11 : 7;
                        clues.add(new Clue(geoPos, null, "Amethyst " + maturityPct + "%", score, false, ClueOrigin.NATURAL_GROWTH, null, false, surfY, chunkKey));
                    }
                }
            }

            if (checkNatural && kelpBlocks >= 42 && kelpSample != null) {
                int surfY = sampleSurfaceY(chunk, kelpSample.getX(), kelpSample.getY(), kelpSample.getZ());
                clues.add(new Clue(kelpSample, null, "Grown Kelp", 6, false, ClueOrigin.NATURAL_GROWTH, null, false, surfY, chunkKey));
            }
            if (checkNatural && caveVineBlocks >= 34 && vineSample != null) {
                int surfY = sampleSurfaceY(chunk, vineSample.getX(), vineSample.getY(), vineSample.getZ());
                clues.add(new Clue(vineSample, null, "Grown Vines", 6, false, ClueOrigin.NATURAL_GROWTH, null, false, surfY, chunkKey));
            }
        } else if (deepScannedChunks.contains(chunkKey)) {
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
        ClientLevel level = mc.level;
        int minDepth = mod.minDepthBelowSurface.getInt();
        boolean limitY = mod.onlyBelowMaxY.get();
        int maxYLimit = mod.maxYLevel.getInt();
        boolean ignoreLoneEchest = mod.ignoreLoneEnderChests.get();
        boolean filterNatural = mod.filterNaturalStructures.get();
        boolean keepUnloaded = mod.rememberUnloaded.get();
        boolean allowNaturalGrowth = mod.detectNaturalGrowth.get();
        boolean allowLighting = mod.detectLighting.get();
        boolean checkGrief = mod.detectGriefed.get();
        boolean hideGriefed = checkGrief && mod.hideGriefed.get();
        int minRequiredScore = mod.minConfidence.get().minScore;

        List<BlockPos> allNaturalAnchors = filterNatural ? new ArrayList<>() : List.of();
        if (filterNatural) {
            for (List<BlockPos> list : naturalAnchorsByChunk.values()) {
                allNaturalAnchors.addAll(list);
            }
        }

        List<Clue> undergroundClues = new ArrayList<>();
        for (Map.Entry<Long, List<Clue>> entry : cluesByChunk.entrySet()) {
            boolean isLoaded = loadedChunks.contains(entry.getKey());
            if (!isLoaded && !keepUnloaded) continue;

            for (Clue clue : entry.getValue()) {
                if (clue.origin() == ClueOrigin.NATURAL_GROWTH && !allowNaturalGrowth) continue;
                if (clue.origin() == ClueOrigin.LIGHTING && !allowLighting) continue;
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

            int totalScore = 0;
            boolean hasPlayerExclusive = false;
            boolean hasNonNaturalClue = false;
            boolean hasNaturalGrowthClue = false;
            boolean hasNonEnderChestClue = false;
            boolean anyLoaded = false;

            double sumX = 0, sumY = 0, sumZ = 0;
            int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
            int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
            int maxSurfaceY = Integer.MIN_VALUE;

            Map<String, Integer> counts = new LinkedHashMap<>();
            List<BaseBlockOutline> blockOutlines = new ArrayList<>();
            Set<BlockPos> mergedDoubleChests = new HashSet<>();

            for (Clue c : cluster) {
                if (c.playerExclusive()) hasPlayerExclusive = true;
                if (c.origin() == ClueOrigin.NATURAL_GROWTH) {
                    hasNaturalGrowthClue = true;
                } else {
                    hasNonNaturalClue = true;
                }
                if (c.origin() != ClueOrigin.ENDER_CHEST) {
                    hasNonEnderChestClue = true;
                }
                if (loadedChunks.contains(c.chunkKey())) anyLoaded = true;

                int weight = c.score();
                if (filterNatural && !c.playerExclusive() && c.origin() != ClueOrigin.NATURAL_GROWTH
                        && isNearNaturalAnchor(c.pos(), allNaturalAnchors)) {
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

                    // Collect exact individual block outline for chests, shulkers, droppers, barrels, furnaces & workstations
                    if (c.highlightKind() != null) {
                        if (c.highlightKind() == BlockHighlightKind.CHEST && c.connectedPos() != null && !c.connectedPos().equals(p)) {
                            if (mergedDoubleChests.add(p)) {
                                mergedDoubleChests.add(c.connectedPos());
                                blockOutlines.add(new BaseBlockOutline(createMergedBlockBox(p, c.connectedPos()), BlockHighlightKind.CHEST));
                            }
                        } else if (c.highlightKind() != BlockHighlightKind.CHEST || !mergedDoubleChests.contains(p)) {
                            blockOutlines.add(new BaseBlockOutline(createSingleBlockBox(p), c.highlightKind()));
                        }
                    }
                }
            }

            // Never treat a lone Ender Chest (or cluster of ONLY Ender Chests) as a base!
            if (ignoreLoneEchest && !hasNonEnderChestClue) {
                continue;
            }

            // Ignore a single lone crafting table or lone furnace or lone light dropped in a tunnel
            if (ignoreLoneEchest && cluster.size() == 1 && !hasNaturalGrowthClue && totalScore < 8) {
                continue;
            }

            if (hasNonNaturalClue && hasNaturalGrowthClue) {
                totalScore += 5;
            }
            if (counts.size() >= 3) {
                totalScore += 5;
            } else if (counts.size() == 2) {
                totalScore += 2;
            }

            if (filterNatural && !hasPlayerExclusive && !hasNaturalGrowthClue && totalScore < 6) {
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

            BaseStatus status;
            String statusReason = "";
            if (!hasNonNaturalClue && hasNaturalGrowthClue) {
                status = BaseStatus.NATURAL_HINT;
                statusReason = "Player-Loaded Chunk";
            } else if (checkGrief) {
                long regionKey = ChunkPos.pack(anchor.getX() >> 4, anchor.getZ() >> 4);
                GriefReport report = (anyLoaded && level != null)
                        ? assessGriefStatus(level, cluster, footprint)
                        : cachedGriefByRegion.getOrDefault(regionKey, new GriefReport(BaseStatus.INTACT, ""));
                if (anyLoaded && level != null) {
                    cachedGriefByRegion.put(regionKey, report);
                }
                status = report.status();
                statusReason = report.reason();
            } else {
                status = BaseStatus.INTACT;
            }

            if (hideGriefed && status == BaseStatus.GRIEFED) {
                continue;
            }

            SuspectedBase base = new SuspectedBase(center, anchor, footprint, blockOutlines, surfY, depth, totalScore, tier, status, statusReason, cluster.size(), summary, anyLoaded);
            results.add(base);

            maybeSendAlert(mc, mod, base);
        }

        suspectedBases = results;
        mod.setDetectedBaseCount(results.size());
    }

    private GriefReport assessGriefStatus(ClientLevel level, List<Clue> cluster, AABB footprint) {
        int griefScore = 0;
        List<String> reasons = new ArrayList<>();

        int storageCount = 0;
        int survivorCount = 0;
        int workstationCount = 0;
        int floatingCount = 0;
        int floorEligibleCount = 0;
        int damagedAnvils = 0;

        for (Clue c : cluster) {
            if (c.origin() == ClueOrigin.STORAGE) storageCount++;
            else if (c.origin() == ClueOrigin.BLAST_SURVIVOR || c.origin() == ClueOrigin.ENDER_CHEST) survivorCount++;
            else if (c.origin() == ClueOrigin.WORKSTATION) workstationCount++;

            BlockPos p = c.pos();
            BlockState curState = level.getBlockState(p);
            if (curState.is(Blocks.DAMAGED_ANVIL) || curState.is(Blocks.CHIPPED_ANVIL)) {
                damagedAnvils++;
            }

            if (c.needsFloorSupport()) {
                floorEligibleCount++;
                BlockState below = level.getBlockState(p.below());
                if (below.isAir() || below.is(Blocks.FIRE) || below.is(Blocks.LAVA) || below.is(Blocks.WATER)) {
                    floatingCount++;
                }
            }
        }

        int minX = (int) Math.floor(Math.max(footprint.minX - 5, footprint.getCenter().x - 14));
        int maxX = (int) Math.ceil(Math.min(footprint.maxX + 5, footprint.getCenter().x + 14));
        int minY = Math.max(level.getMinY() + 1, (int) Math.floor(Math.max(footprint.minY - 4, footprint.getCenter().y - 10)));
        int maxY = Math.min(level.getMaxY() - 1, (int) Math.ceil(Math.min(footprint.maxY + 5, footprint.getCenter().y + 10)));
        int minZ = (int) Math.floor(Math.max(footprint.minZ - 5, footprint.getCenter().z - 14));
        int maxZ = (int) Math.ceil(Math.min(footprint.maxZ + 5, footprint.getCenter().z + 14));

        int fireOrTntCount = 0;
        int witherRoseCount = 0;
        int flowingLavaCount = 0;
        int obsidianCount = 0;
        int airCount = 0;
        int totalSampled = 0;

        BlockPos.MutableBlockPos mpos = new BlockPos.MutableBlockPos();
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    mpos.set(x, y, z);
                    BlockState st = level.getBlockState(mpos);
                    totalSampled++;
                    if (st.isAir()) {
                        airCount++;
                        continue;
                    }
                    Block b = st.getBlock();
                    if (b == Blocks.FIRE || b == Blocks.SOUL_FIRE || b == Blocks.TNT) {
                        fireOrTntCount++;
                    } else if (b == Blocks.WITHER_ROSE) {
                        witherRoseCount++;
                    } else if (b == Blocks.LAVA && !st.getFluidState().isSource()) {
                        flowingLavaCount++;
                    } else if (b == Blocks.OBSIDIAN || b == Blocks.CRYING_OBSIDIAN) {
                        obsidianCount++;
                    }
                }
            }
        }

        double airRatio = totalSampled > 0 ? (airCount / (double) totalSampled) : 0.0;

        if (fireOrTntCount >= 1) {
            griefScore += 4;
            reasons.add("Fire/TNT");
        }
        if (witherRoseCount >= 1) {
            griefScore += 5;
            reasons.add("Wither Grief");
        }
        if (flowingLavaCount >= 8) {
            griefScore += 4;
            reasons.add("Lava Flood");
        }
        if (floatingCount >= 2 || (floorEligibleCount >= 2 && (floatingCount / (double) floorEligibleCount) >= 0.45)) {
            griefScore += 4;
            reasons.add("Floating x" + floatingCount);
        }
        if (storageCount == 0 && (survivorCount >= 1 || obsidianCount >= 4) && airRatio >= 0.35) {
            griefScore += 4;
            reasons.add("Blast Ruins");
        }
        if (damagedAnvils >= 1 && storageCount == 0) {
            griefScore += 2;
            reasons.add("Damaged Anvil");
        }

        if (griefScore >= 4) {
            return new GriefReport(BaseStatus.GRIEFED, String.join(", ", reasons));
        }

        if (storageCount == 0 && (workstationCount >= 2 || survivorCount >= 1 || griefScore >= 2)) {
            String reason = reasons.isEmpty() ? "No Storage Left" : String.join(", ", reasons);
            return new GriefReport(BaseStatus.LOOTED, reason);
        }

        return new GriefReport(BaseStatus.INTACT, "");
    }

    private void maybeSendAlert(Minecraft mc, BaseFinderModule mod, SuspectedBase base) {
        if (!mod.isEnabled() || !mod.chatAlerts.get() || mc.player == null) return;
        long regionKey = ChunkPos.pack(base.anchor().getX() >> 5, base.anchor().getZ() >> 5);
        if (!alertedRegions.add(regionKey)) return;

        int dist = (int) Math.round(mc.player.position().distanceTo(base.center()));
        BlockPos p = base.anchor();

        ChatFormatting prefixColor = switch (base.status()) {
            case GRIEFED -> ChatFormatting.DARK_GRAY;
            case NATURAL_HINT -> ChatFormatting.AQUA;
            case LOOTED -> ChatFormatting.YELLOW;
            case INTACT -> base.tier() == ConfidenceTier.CONFIRMED ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GOLD;
        };

        String header = base.status() == BaseStatus.NATURAL_HINT
                ? "NATURAL BASE CLUE (" + base.depth() + "m deep) at "
                : base.tier().label.toUpperCase() + " Base [" + base.status().badge + "] (" + base.depth() + "m deep) at ";

        String detail = (base.statusReason() != null && !base.statusReason().isEmpty())
                ? (base.statusReason() + " | " + base.evidenceSummary())
                : base.evidenceSummary();

        Component msg = Component.literal("[Lumina BaseFinder] ")
                .withStyle(prefixColor)
                .append(Component.literal(header).withStyle(ChatFormatting.WHITE))
                .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ()).withStyle(ChatFormatting.AQUA))
                .append(Component.literal(" (" + dist + "m away) — " + detail).withStyle(ChatFormatting.GRAY));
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

    private static AABB createSingleBlockBox(BlockPos p) {
        return new AABB(p.getX() + 0.01, p.getY() + 0.01, p.getZ() + 0.01,
                p.getX() + 0.99, p.getY() + 0.99, p.getZ() + 0.99);
    }

    private static AABB createMergedBlockBox(BlockPos a, BlockPos b) {
        return new AABB(
                Math.min(a.getX(), b.getX()) + 0.01,
                Math.min(a.getY(), b.getY()) + 0.01,
                Math.min(a.getZ(), b.getZ()) + 0.01,
                Math.max(a.getX(), b.getX()) + 0.99,
                Math.max(a.getY(), b.getY()) + 0.99,
                Math.max(a.getZ(), b.getZ()) + 0.99
        );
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
            return new Clue(pos.immutable(), null, "Beacon", 14, true, ClueOrigin.BLAST_SURVIVOR, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof ShulkerBoxBlockEntity) {
            return new Clue(pos.immutable(), null, "Shulker", 8, true, ClueOrigin.STORAGE, BlockHighlightKind.SHULKER, true, surfaceY, chunkKey);
        }
        if (be instanceof EnchantingTableBlockEntity) {
            return new Clue(pos.immutable(), null, "Enchanting", 9, true, ClueOrigin.BLAST_SURVIVOR, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof EnderChestBlockEntity) {
            // Ender Chest is supporting evidence only — never enough to trigger a base by itself!
            return new Clue(pos.immutable(), null, "Ender Chest", 2, false, ClueOrigin.ENDER_CHEST, BlockHighlightKind.ENDER_CHEST, true, surfaceY, chunkKey);
        }
        if (be instanceof ConduitBlockEntity) {
            return new Clue(pos.immutable(), null, "Conduit", 9, true, ClueOrigin.BLAST_SURVIVOR, BlockHighlightKind.WORKSTATION, false, surfaceY, chunkKey);
        }
        if (be instanceof CrafterBlockEntity) {
            return new Clue(pos.immutable(), null, "Crafter", 6, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof JukeboxBlockEntity) {
            return new Clue(pos.immutable(), null, "Jukebox", 6, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof ChiseledBookShelfBlockEntity) {
            return new Clue(pos.immutable(), null, "Bookshelf", 5, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof BrewingStandBlockEntity) {
            return new Clue(pos.immutable(), null, "Brewing", 5, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof ComparatorBlockEntity) {
            return new Clue(pos.immutable(), null, "Redstone", 5, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (be instanceof HopperBlockEntity) {
            return new Clue(pos.immutable(), null, "Hopper", 4, true, ClueOrigin.WORKSTATION, BlockHighlightKind.HOPPER, false, surfaceY, chunkKey);
        }
        if (be instanceof AbstractFurnaceBlockEntity) {
            return new Clue(pos.immutable(), null, "Furnace", 4, true, ClueOrigin.WORKSTATION, BlockHighlightKind.FURNACE, true, surfaceY, chunkKey);
        }
        if (be instanceof SignBlockEntity) {
            return new Clue(pos.immutable(), null, "Sign", 3, true, ClueOrigin.WORKSTATION, null, false, surfaceY, chunkKey);
        }
        if (be instanceof CampfireBlockEntity) {
            return new Clue(pos.immutable(), null, "Campfire", 3, true, ClueOrigin.WORKSTATION, null, true, surfaceY, chunkKey);
        }
        if (be instanceof DropperBlockEntity) {
            return new Clue(pos.immutable(), null, "Dropper", 3, false, ClueOrigin.STORAGE, BlockHighlightKind.DROPPER, true, surfaceY, chunkKey);
        }
        if (be instanceof DispenserBlockEntity) {
            return new Clue(pos.immutable(), null, "Dispenser", 3, false, ClueOrigin.STORAGE, BlockHighlightKind.DROPPER, true, surfaceY, chunkKey);
        }
        if (be instanceof BarrelBlockEntity) {
            return new Clue(pos.immutable(), null, "Barrel", 3, false, ClueOrigin.STORAGE, BlockHighlightKind.BARREL, true, surfaceY, chunkKey);
        }
        if (be instanceof ChestBlockEntity) {
            BlockPos connected = null;
            BlockState state = be.getBlockState();
            if (state.getBlock() instanceof ChestBlock) {
                DoubleBlockCombiner.BlockType type = ChestBlock.getBlockType(state);
                if (type != DoubleBlockCombiner.BlockType.SINGLE) {
                    connected = ChestBlock.getConnectedBlockPos(pos, state);
                }
            }
            return new Clue(pos.immutable(), connected != null ? connected.immutable() : null, "Chest", 2, false, ClueOrigin.STORAGE, BlockHighlightKind.CHEST, true, surfaceY, chunkKey);
        }
        return null;
    }

    private static boolean isDeepScanInteresting(BlockState state) {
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
                || b == Blocks.WHEAT
                || b == Blocks.CARROTS
                || b == Blocks.POTATOES
                || b == Blocks.BEETROOTS
                || b == Blocks.SUGAR_CANE
                || b == Blocks.BAMBOO
                || b == Blocks.LAVA_CAULDRON
                || b == Blocks.WATER_CAULDRON
                || b == Blocks.LANTERN
                || b == Blocks.SOUL_LANTERN
                || b == Blocks.SEA_LANTERN
                || b == Blocks.GLOWSTONE
                || b == Blocks.JACK_O_LANTERN
                || b == Blocks.OCHRE_FROGLIGHT
                || b == Blocks.VERDANT_FROGLIGHT
                || b == Blocks.PEARLESCENT_FROGLIGHT
                || b == Blocks.SOUL_TORCH
                || b == Blocks.SOUL_WALL_TORCH
                || b == Blocks.COPPER_TORCH
                || b == Blocks.COPPER_WALL_TORCH
                || b instanceof AnvilBlock
                || b instanceof BedBlock
                || b instanceof NetherPortalBlock;
    }

    private static Clue classifyDeepBlock(BlockState state, BlockPos pos, int surfaceY, long chunkKey,
                                          boolean checkWorkstations, boolean checkLighting) {
        Block b = state.getBlock();

        if (checkLighting) {
            if (b == Blocks.LANTERN || b == Blocks.SOUL_LANTERN || b == Blocks.SEA_LANTERN
                    || b == Blocks.GLOWSTONE || b == Blocks.JACK_O_LANTERN
                    || b == Blocks.OCHRE_FROGLIGHT || b == Blocks.VERDANT_FROGLIGHT || b == Blocks.PEARLESCENT_FROGLIGHT
                    || b == Blocks.SOUL_TORCH || b == Blocks.SOUL_WALL_TORCH
                    || b == Blocks.COPPER_TORCH || b == Blocks.COPPER_WALL_TORCH) {
                return new Clue(pos, null, "Lighting", 3, true, ClueOrigin.LIGHTING, null, false, surfaceY, chunkKey);
            }
        }

        if (!checkWorkstations) return null;

        if (b instanceof NetherPortalBlock) {
            return new Clue(pos, null, "Portal", 10, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, false, surfaceY, chunkKey);
        }
        if (b == Blocks.RESPAWN_ANCHOR || b == Blocks.LODESTONE) {
            return new Clue(pos, null, "Anchor", 9, true, ClueOrigin.BLAST_SURVIVOR, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (b instanceof AnvilBlock) {
            return new Clue(pos, null, "Anvil", 7, true, ClueOrigin.BLAST_SURVIVOR, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (b instanceof BedBlock) {
            return new Clue(pos, null, "Bed", 6, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (b == Blocks.LAVA_CAULDRON || b == Blocks.WATER_CAULDRON) {
            return new Clue(pos, null, "Dripstone Farm", 7, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (b == Blocks.CRAFTING_TABLE) {
            return new Clue(pos, null, "Crafting", 4, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (b == Blocks.GRINDSTONE || b == Blocks.SMITHING_TABLE || b == Blocks.STONECUTTER
                || b == Blocks.LOOM || b == Blocks.CARTOGRAPHY_TABLE || b == Blocks.FLETCHING_TABLE) {
            return new Clue(pos, null, "Workstation", 5, true, ClueOrigin.WORKSTATION, BlockHighlightKind.WORKSTATION, true, surfaceY, chunkKey);
        }
        if (b == Blocks.PISTON || b == Blocks.STICKY_PISTON || b == Blocks.OBSERVER || b == Blocks.REDSTONE_LAMP) {
            return new Clue(pos, null, "Redstone", 4, true, ClueOrigin.WORKSTATION, null, false, surfaceY, chunkKey);
        }
        if (b == Blocks.FARMLAND || b == Blocks.NETHER_WART || b == Blocks.WHEAT || b == Blocks.CARROTS
                || b == Blocks.POTATOES || b == Blocks.BEETROOTS || b == Blocks.SUGAR_CANE || b == Blocks.BAMBOO) {
            return new Clue(pos, null, "Farm", 4, true, ClueOrigin.WORKSTATION, null, false, surfaceY, chunkKey);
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
