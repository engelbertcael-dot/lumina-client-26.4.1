package com.lumina.client.world;

import com.lumina.client.LuminaClient;
import com.lumina.client.module.impl.SoundFinderModule;
import com.lumina.client.module.impl.SoundFinderModule.SoundCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class SoundTracker implements SoundEventListener {
    private static final int MAX_ACTIVE_PINGS = 140;
    private static final double BASE_CLUSTER_RADIUS = 24.0;
    private static final long ALERT_COOLDOWN_MS = 12_000L;

    public record SoundPing(
            Vec3 pos,
            BlockPos blockPos,
            SoundCategory category,
            String soundName,
            long timestampMs,
            float volume
    ) {
    }

    public static final class BaseHotspot {
        private Vec3 center;
        private BlockPos anchor;
        private int hitCount;
        private String lastSoundName;
        private long lastSeenMs;
        private boolean alerted;

        public BaseHotspot(Vec3 center, String soundName, long nowMs) {
            this.center = center;
            this.anchor = BlockPos.containing(center);
            this.hitCount = 1;
            this.lastSoundName = soundName;
            this.lastSeenMs = nowMs;
            this.alerted = false;
        }

        public synchronized void recordHit(Vec3 newPos, String soundName, long nowMs) {
            int nextCount = hitCount + 1;
            double w = Math.min(hitCount, 12);
            this.center = new Vec3(
                    (center.x * w + newPos.x) / (w + 1.0),
                    (center.y * w + newPos.y) / (w + 1.0),
                    (center.z * w + newPos.z) / (w + 1.0)
            );
            this.anchor = BlockPos.containing(this.center);
            this.hitCount = nextCount;
            this.lastSoundName = soundName;
            this.lastSeenMs = nowMs;
        }

        public Vec3 center() {
            return center;
        }

        public BlockPos anchor() {
            return anchor;
        }

        public int hitCount() {
            return hitCount;
        }

        public String lastSoundName() {
            return lastSoundName;
        }

        public long lastSeenMs() {
            return lastSeenMs;
        }

        public boolean isAlerted() {
            return alerted;
        }

        public void markAlerted() {
            this.alerted = true;
        }
    }

    private final List<SoundPing> activePings = new CopyOnWriteArrayList<>();
    private final List<BaseHotspot> baseHotspots = new CopyOnWriteArrayList<>();
    private final Map<String, Long> alertCooldowns = new ConcurrentHashMap<>();

    private volatile boolean attached = false;
    private volatile String activeDimensionKey = "";

    public void attachIfNeeded(Minecraft mc) {
        if (!attached && mc.getSoundManager() != null) {
            mc.getSoundManager().addListener(this);
            attached = true;
        }
    }

    public void clear() {
        activePings.clear();
        baseHotspots.clear();
        alertCooldowns.clear();
    }

    public void onClientTick(Minecraft mc) {
        attachIfNeeded(mc);
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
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

        SoundFinderModule mod = LuminaClient.getInstance().getModuleManager().get(SoundFinderModule.class);
        long now = System.currentTimeMillis();
        long maxAgeMs = (mod != null ? mod.pingDuration.getInt() : 18) * 1000L;
        activePings.removeIf(p -> (now - p.timestampMs()) > maxAgeMs);

        if (mod != null) {
            int threshold = mod.baseHotspotThreshold.getInt();
            int confirmedHotspots = 0;
            for (BaseHotspot h : baseHotspots) {
                if (h.hitCount() >= threshold) confirmedHotspots++;
            }
            mod.setCounts(activePings.size(), confirmedHotspots);
        }
    }

    @Override
    public void onPlaySound(SoundInstance sound, WeighedSoundEvents soundEvent, float range, boolean attenuate) {
        if (sound == null || sound.isRelative()) return;

        SoundFinderModule mod = LuminaClient.getInstance().getModuleManager().get(SoundFinderModule.class);
        if (mod == null || !mod.isEnabled()) return;

        SoundSource source = sound.getSource();
        if (source == SoundSource.UI || source == SoundSource.MUSIC || source == SoundSource.RECORDS) {
            return;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;

        double sx = sound.getX();
        double sy = sound.getY();
        double sz = sound.getZ();
        if (Double.isNaN(sx) || Double.isNaN(sy) || Double.isNaN(sz)) return;
        if (sx == 0.0 && sy == 0.0 && sz == 0.0) return;

        Vec3 soundPos = new Vec3(sx, sy, sz);
        Vec3 playerPos = mc.player.position();
        double dist = playerPos.distanceTo(soundPos);

        if (mod.ignoreSelf.get() && dist <= mod.selfIgnoreRadius.get()) {
            return;
        }

        Identifier id = sound.getIdentifier();
        String path = id != null ? id.getPath().toLowerCase(Locale.ROOT) : "";
        SoundCategory category = classifySound(path, source);
        if (category == null || !mod.isCategoryEnabled(category)) {
            return;
        }

        long now = System.currentTimeMillis();
        String prettyName = formatSoundLabel(path, category);
        BlockPos blockPos = BlockPos.containing(soundPos);

        // Deduplicate rapid repeated sounds at nearly the exact same spot
        for (int i = activePings.size() - 1; i >= 0; i--) {
            SoundPing existing = activePings.get(i);
            if (existing.category() == category
                    && existing.pos().distanceToSqr(soundPos) <= 4.0
                    && (now - existing.timestampMs()) < 1500L) {
                activePings.set(i, new SoundPing(soundPos, blockPos, category, prettyName, now, sound.getVolume()));
                recordHotspotIfBase(mc, mod, category, soundPos, prettyName, now);
                return;
            }
        }

        if (activePings.size() >= MAX_ACTIVE_PINGS) {
            activePings.removeFirst();
        }
        activePings.add(new SoundPing(soundPos, blockPos, category, prettyName, now, sound.getVolume()));

        recordHotspotIfBase(mc, mod, category, soundPos, prettyName, now);
        maybeSendChatAlert(mc, mod, category, prettyName, blockPos, (int) Math.round(dist), now);
    }

    private void recordHotspotIfBase(Minecraft mc, SoundFinderModule mod, SoundCategory category, Vec3 pos, String soundName, long now) {
        if (!mod.rememberBaseHotspots.get()) return;
        if (category != SoundCategory.BASE && category != SoundCategory.FARM) return;

        double radiusSq = BASE_CLUSTER_RADIUS * BASE_CLUSTER_RADIUS;
        BaseHotspot matched = null;
        for (BaseHotspot h : baseHotspots) {
            if (h.center().distanceToSqr(pos) <= radiusSq) {
                matched = h;
                break;
            }
        }

        if (matched == null) {
            matched = new BaseHotspot(pos, soundName, now);
            baseHotspots.add(matched);
        } else {
            matched.recordHit(pos, soundName, now);
        }

        int threshold = mod.baseHotspotThreshold.getInt();
        if (mod.chatAlerts.get() && matched.hitCount() >= threshold && !matched.isAlerted() && mc.player != null) {
            matched.markAlerted();
            BlockPos p = matched.anchor();
            int dist = (int) Math.round(mc.player.position().distanceTo(matched.center()));
            Component msg = Component.literal("[Lumina Sound] ")
                    .withStyle(ChatFormatting.GOLD)
                    .append(Component.literal("Detected Base Activity (" + matched.hitCount() + "x " + soundName + ") at ")
                            .withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(p.getX() + ", " + p.getY() + ", " + p.getZ())
                            .withStyle(ChatFormatting.AQUA))
                    .append(Component.literal(" (" + dist + "m away)").withStyle(ChatFormatting.GRAY));
            mc.player.sendSystemMessage(msg);
        }
    }

    private void maybeSendChatAlert(Minecraft mc, SoundFinderModule mod, SoundCategory category, String soundName, BlockPos pos, int dist, long now) {
        if (!mod.chatAlerts.get() || mc.player == null) return;
        if (category != SoundCategory.PLAYER && category != SoundCategory.GLOBAL) return;

        // Group alerts per 32-block region & category to prevent spam
        String regionKey = category.name() + ":" + (pos.getX() >> 5) + ":" + (pos.getZ() >> 5);
        Long last = alertCooldowns.get(regionKey);
        if (last != null && (now - last) < ALERT_COOLDOWN_MS) return;
        alertCooldowns.put(regionKey, now);

        ChatFormatting accent = (category == SoundCategory.PLAYER) ? ChatFormatting.AQUA : ChatFormatting.RED;
        String prefix = (category == SoundCategory.PLAYER) ? "Player Sound" : "Loud Event";
        Component msg = Component.literal("[Lumina Sound] ")
                .withStyle(accent)
                .append(Component.literal(prefix + " (" + soundName + ") at ").withStyle(ChatFormatting.WHITE))
                .append(Component.literal(pos.getX() + ", " + pos.getY() + ", " + pos.getZ()).withStyle(ChatFormatting.YELLOW))
                .append(Component.literal(" (" + dist + "m away)").withStyle(ChatFormatting.GRAY));
        mc.player.sendSystemMessage(msg);
    }

    public List<SoundPing> getActivePings() {
        return activePings;
    }

    public List<BaseHotspot> getConfirmedHotspots(int minHits) {
        List<BaseHotspot> result = new ArrayList<>();
        for (BaseHotspot h : baseHotspots) {
            if (h.hitCount() >= minHits) {
                result.add(h);
            }
        }
        return result;
    }

    public SoundPing findNearestPing(Vec3 origin, SoundFinderModule mod) {
        SoundPing best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (SoundPing ping : activePings) {
            if (mod != null && !mod.isCategoryEnabled(ping.category())) continue;
            double d = origin.distanceToSqr(ping.pos());
            if (d < bestDistSq) {
                bestDistSq = d;
                best = ping;
            }
        }
        return best;
    }

    public BaseHotspot findNearestHotspot(Vec3 origin, int minHits) {
        BaseHotspot best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (BaseHotspot h : baseHotspots) {
            if (h.hitCount() < minHits) continue;
            double d = origin.distanceToSqr(h.center());
            if (d < bestDistSq) {
                bestDistSq = d;
                best = h;
            }
        }
        return best;
    }

    private static SoundCategory classifySound(String path, SoundSource source) {
        if (path == null || path.isEmpty()) return null;

        // Ignore ambient cave/weather background hum
        if (path.startsWith("ambient.") || path.equals("weather.rain") || path.equals("weather.rain.above")) {
            return null;
        }

        // 1. Loud / Global Events (high priority, heard far away)
        if (containsAny(path,
                "explode", "tnt.primed", "lightning_bolt", "thunder",
                "wither.spawn", "wither.death", "ender_dragon.death", "ender_dragon.growl",
                "end_portal.spawn", "raid.horn", "warden.emerge", "warden.sonic_boom",
                "trial_spawner", "vault.", "ominous_bottle", "breeze.wind_burst")) {
            return SoundCategory.GLOBAL;
        }

        // 2. Base, Storage, Portal, Beacon & Redstone Activity
        if (containsAny(path,
                "chest", "shulker_box", "barrel", "ender_chest",
                "door", "trapdoor", "fence_gate", "piston", "dispenser", "dropper",
                "lever", "button", "pressure_plate", "comparator", "tripwire",
                "portal", "beacon", "conduit", "respawn_anchor", "lodestone",
                "furnace", "blastfurnace", "smoker", "brewing_stand", "anvil",
                "grindstone", "enchantment_table", "smithing_table", "stonecutter",
                "loom", "cartography_table", "crafter", "composter", "campfire",
                "bell", "note_block", "minecart", "sculk_sensor", "calibrated_sculk")) {
            return SoundCategory.BASE;
        }

        // 3. Player Sounds (footsteps, combat, movement, tools, eating, block interactions)
        if (source == SoundSource.PLAYERS || containsAny(path,
                "entity.player", "item.elytra", "entity.firework_rocket",
                "entity.ender_pearl", "item.chorus_fruit", "entity.arrow",
                "item.crossbow", "item.shield", "item.trident", "item.mace",
                "entity.fishing_bobber", "entity.experience_orb",
                "item.armor.equip", "item.totem", "item.bucket", "item.flintandsteel",
                ".place", ".break", ".hit")) {
            return SoundCategory.PLAYER;
        }

        // 4. Villager / Mob Farm Activity
        if (containsAny(path,
                "entity.villager", "entity.iron_golem", "entity.cow", "entity.sheep",
                "entity.pig", "entity.chicken", "entity.bee", "entity.allay",
                "entity.cat", "entity.wolf", "entity.horse")) {
            return SoundCategory.FARM;
        }

        return null;
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) {
            if (value.contains(needle)) return true;
        }
        return false;
    }

    private static String formatSoundLabel(String path, SoundCategory category) {
        if (path == null || path.isEmpty()) return category.label;

        if (path.contains("chest")) return "Chest";
        if (path.contains("shulker_box")) return "Shulker";
        if (path.contains("barrel")) return "Barrel";
        if (path.contains("piston")) return "Piston";
        if (path.contains("portal")) return "Portal";
        if (path.contains("beacon")) return "Beacon";
        if (path.contains("door") || path.contains("trapdoor") || path.contains("fence_gate")) return "Door/Gate";
        if (path.contains("furnace") || path.contains("smoker")) return "Furnace";
        if (path.contains("anvil")) return "Anvil";
        if (path.contains("crafter")) return "Crafter";
        if (path.contains("dispenser")) return "Dispenser";
        if (path.contains("dropper")) return "Dropper";
        if (path.contains("elytra")) return "Elytra";
        if (path.contains("firework_rocket")) return "Rocket";
        if (path.contains("ender_pearl")) return "Ender Pearl";
        if (path.contains("explode") || path.contains("tnt")) return "Explosion";
        if (path.contains("thunder") || path.contains("lightning")) return "Thunder";
        if (path.contains("wither")) return "Wither";
        if (path.contains("villager")) return "Villager";
        if (path.contains("step")) return "Footsteps";
        if (path.contains("swim") || path.contains("splash")) return "Water/Swim";
        if (path.contains("break")) return "Block Break";
        if (path.contains("place")) return "Block Place";
        if (path.contains("attack") || path.contains("hurt")) return "Combat";
        if (path.contains("eat") || path.contains("drink")) return "Eat/Drink";

        // Fallback: clean last 2 segments of sound path
        String[] parts = path.split("\\.");
        String tail = parts.length >= 2 ? parts[parts.length - 2] + " " + parts[parts.length - 1] : path;
        tail = tail.replace('_', ' ');
        StringBuilder sb = new StringBuilder(tail.length());
        boolean cap = true;
        for (int i = 0; i < tail.length(); i++) {
            char c = tail.charAt(i);
            if (c == ' ') {
                cap = true;
                sb.append(c);
            } else if (cap) {
                sb.append(Character.toUpperCase(c));
                cap = false;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
