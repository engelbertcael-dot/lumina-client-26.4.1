package com.lumina.client.world;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.DebrisFinderModule;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

public class DebrisScanner {
    private static final Predicate<BlockState> DEBRIS_PREDICATE = state -> state.is(Blocks.ANCIENT_DEBRIS);

    public record DebrisBlock(BlockPos pos, long chunkKey) {
        public Vec3 center() {
            return Vec3.atCenterOf(pos);
        }
    }

    public record DebrisVein(Vec3 center, BlockPos anchor, int size, boolean loaded) {
    }

    private final Map<Long, List<DebrisBlock>> debrisByChunk = new ConcurrentHashMap<>();
    private final Set<Long> loadedChunks = ConcurrentHashMap.newKeySet();
    private final Set<Long> scannedChunks = ConcurrentHashMap.newKeySet();
    private final Set<BlockPos> alertedVeins = ConcurrentHashMap.newKeySet();

    private volatile String activeDimensionKey = "";
    private volatile List<DebrisVein> cachedVeins = List.of();
    private volatile boolean veinsDirty = true;
    private int tickCounter = 0;

    public void clear() {
        debrisByChunk.clear();
        loadedChunks.clear();
        scannedChunks.clear();
        alertedVeins.clear();
        cachedVeins = List.of();
        veinsDirty = true;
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

    private boolean isDimensionAllowed(ClientLevel level, DebrisFinderModule mod) {
        if (level == null) return false;
        if (mod != null && mod.onlyInNether.get()) {
            return level.dimension().equals(Level.NETHER);
        }
        return true;
    }

    public void onChunkLoad(ClientLevel level, LevelChunk chunk) {
        if (level == null || chunk == null) return;
        ensureDimension(level);
        DebrisFinderModule mod = LuminaClient.getInstance().getModuleManager().get(DebrisFinderModule.class);
        if (!isDimensionAllowed(level, mod)) return;

        long key = chunk.getPos().pack();
        loadedChunks.add(key);
        scanChunk(level, chunk);
    }

    public void onChunkUnload(ClientLevel level, LevelChunk chunk) {
        if (chunk == null) return;
        long key = chunk.getPos().pack();
        loadedChunks.remove(key);
        scannedChunks.remove(key);

        DebrisFinderModule mod = LuminaClient.getInstance().getModuleManager().get(DebrisFinderModule.class);
        if (mod == null || !mod.rememberUnloaded.get()) {
            if (debrisByChunk.remove(key) != null) {
                veinsDirty = true;
            }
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

        DebrisFinderModule mod = LuminaClient.getInstance().getModuleManager().get(DebrisFinderModule.class);
        if (mod == null || !mod.isEnabled()) return;
        if (!isDimensionAllowed(level, mod)) {
            mod.setFoundCount(0);
            return;
        }

        tickCounter++;
        int cx = mc.player.chunkPosition().x();
        int cz = mc.player.chunkPosition().z();

        // Fast near-player rescan every 8 ticks (within 3 chunks) so mined Ancient Debris vanishes immediately!
        if (tickCounter % 8 == 0) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                    if (chunk != null) {
                        long key = chunk.getPos().pack();
                        loadedChunks.add(key);
                        scanChunk(level, chunk);
                    }
                }
            }
        }

        // Full view-distance incremental scan every 15 ticks
        if (tickCounter % 15 == 0) {
            int viewDist = Math.max(8, mc.options.renderDistance().get() + 1);
            int radius = Math.min(32, Math.max(viewDist, (int) Math.ceil(mod.maxRange.get() / 16.0) + 1));

            Set<Long> activeNow = new HashSet<>();
            int scanBudget = 32;

            for (int dx = -radius; dx <= radius; dx++) {
                for (int dz = -radius; dz <= radius; dz++) {
                    LevelChunk chunk = level.getChunkSource().getChunk(cx + dx, cz + dz, ChunkStatus.FULL, false);
                    if (chunk == null) continue;
                    long key = chunk.getPos().pack();
                    activeNow.add(key);

                    if (!scannedChunks.contains(key) && scanBudget > 0) {
                        scanBudget--;
                        scanChunk(level, chunk);
                    }
                }
            }

            loadedChunks.clear();
            loadedChunks.addAll(activeNow);

            if (!mod.rememberUnloaded.get()) {
                if (debrisByChunk.keySet().removeIf(k -> !activeNow.contains(k))) {
                    veinsDirty = true;
                }
            }
        }

        if (veinsDirty || tickCounter % 20 == 0) {
            rebuildVeins(mc, mod);
        }
    }

    private void scanChunk(ClientLevel level, LevelChunk chunk) {
        long chunkKey = chunk.getPos().pack();
        scannedChunks.add(chunkKey);

        LevelChunkSection[] sections = chunk.getSections();
        int minSectionY = level.getMinY() >> 4;
        int chunkMinX = chunk.getPos().getMinBlockX();
        int chunkMinZ = chunk.getPos().getMinBlockZ();

        List<DebrisBlock> found = null;

        for (int si = 0; si < sections.length; si++) {
            LevelChunkSection section = sections[si];
            if (section == null || section.hasOnlyAir()) continue;
            // O(1) palette check — skips 95%+ of Nether sections in 1 nanosecond!
            if (!section.maybeHas(DEBRIS_PREDICATE)) continue;

            int sectionBaseY = (minSectionY + si) << 4;
            for (int y = 0; y < 16; y++) {
                int wy = sectionBaseY + y;
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = section.getBlockState(x, y, z);
                        if (state.is(Blocks.ANCIENT_DEBRIS)) {
                            if (found == null) found = new ArrayList<>(4);
                            found.add(new DebrisBlock(new BlockPos(chunkMinX + x, wy, chunkMinZ + z), chunkKey));
                        }
                    }
                }
            }
        }

        if (found == null || found.isEmpty()) {
            if (debrisByChunk.remove(chunkKey) != null) {
                veinsDirty = true;
            }
        } else {
            List<DebrisBlock> prev = debrisByChunk.put(chunkKey, found);
            if (prev == null || prev.size() != found.size()) {
                veinsDirty = true;
            }
        }
    }

    private void rebuildVeins(Minecraft mc, DebrisFinderModule mod) {
        veinsDirty = false;
        int minY = mod.minY.getInt();
        int maxY = mod.maxY.getInt();
        boolean keepUnloaded = mod.rememberUnloaded.get();

        List<DebrisBlock> eligible = new ArrayList<>();
        for (Map.Entry<Long, List<DebrisBlock>> entry : debrisByChunk.entrySet()) {
            boolean isLoaded = loadedChunks.contains(entry.getKey());
            if (!isLoaded && !keepUnloaded) continue;
            for (DebrisBlock b : entry.getValue()) {
                int y = b.pos().getY();
                if (y < minY || y > maxY) continue;
                eligible.add(b);
            }
        }

        if (eligible.isEmpty()) {
            cachedVeins = List.of();
            return;
        }

        boolean[] visited = new boolean[eligible.size()];
        List<DebrisVein> veins = new ArrayList<>();

        for (int i = 0; i < eligible.size(); i++) {
            if (visited[i]) continue;
            List<DebrisBlock> group = new ArrayList<>();
            List<Integer> queue = new ArrayList<>();
            queue.add(i);
            visited[i] = true;

            for (int q = 0; q < queue.size(); q++) {
                DebrisBlock cur = eligible.get(queue.get(q));
                group.add(cur);
                BlockPos cp = cur.pos();
                for (int j = 0; j < eligible.size(); j++) {
                    if (visited[j]) continue;
                    BlockPos op = eligible.get(j).pos();
                    if (Math.abs(cp.getX() - op.getX()) <= 2
                            && Math.abs(cp.getY() - op.getY()) <= 2
                            && Math.abs(cp.getZ() - op.getZ()) <= 2) {
                        visited[j] = true;
                        queue.add(j);
                    }
                }
            }

            double sx = 0, sy = 0, sz = 0;
            boolean anyLoaded = false;
            for (DebrisBlock b : group) {
                sx += b.pos().getX() + 0.5;
                sy += b.pos().getY() + 0.5;
                sz += b.pos().getZ() + 0.5;
                if (loadedChunks.contains(b.chunkKey())) anyLoaded = true;
            }
            Vec3 center = new Vec3(sx / group.size(), sy / group.size(), sz / group.size());
            BlockPos anchor = group.getFirst().pos();
            DebrisVein vein = new DebrisVein(center, anchor, group.size(), anyLoaded);
            veins.add(vein);

            if (mod.chatAlerts.get() && mc.player != null) {
                double maxRangeSq = mod.maxRange.get() * mod.maxRange.get();
                if (mc.player.position().distanceToSqr(center) <= maxRangeSq && alertedVeins.add(anchor)) {
                    int dist = (int) Math.round(mc.player.position().distanceTo(center));
                    Component msg = Component.literal("[Lumina Debris] ")
                            .withStyle(ChatFormatting.GOLD)
                            .append(Component.literal("Found Ancient Debris (x" + group.size() + ") at ").withStyle(ChatFormatting.WHITE))
                            .append(Component.literal(anchor.getX() + ", " + anchor.getY() + ", " + anchor.getZ()).withStyle(ChatFormatting.AQUA))
                            .append(Component.literal(" (" + dist + "m away)").withStyle(ChatFormatting.GRAY));
                    mc.player.sendSystemMessage(msg);
                }
            }
        }

        cachedVeins = veins;
    }

    public Collection<List<DebrisBlock>> getAllDebrisChunks() {
        return debrisByChunk.values();
    }

    public List<DebrisVein> getVeins() {
        return cachedVeins;
    }

    public boolean isChunkLoaded(long chunkKey) {
        return loadedChunks.contains(chunkKey);
    }

    public DebrisVein findNearestVein(Vec3 origin, DebrisFinderModule mod) {
        if (mod == null) return null;
        double maxRangeSq = mod.maxRange.get() * mod.maxRange.get();
        DebrisVein best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (DebrisVein v : cachedVeins) {
            double d = origin.distanceToSqr(v.center());
            if (d <= maxRangeSq && d < bestDistSq) {
                bestDistSq = d;
                best = v;
            }
        }
        return best;
    }
}
