package com.lwi.luckystats.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/**
 * Read/write access to the per-player Lucky Stats CompoundTag, stored under
 * {@code player.getPersistentData().getCompound("luckystats")}. Saved per-world and carried
 * across logout and dimension changes natively; carried across respawn AND End-return (credits) by
 * the {@code PlayerEvent.Clone} handler in StatsEvents -- getPersistentData() is otherwise NOT
 * copied onto the recreated player entity. Together this gives per-player per-world stats.
 *
 * <p>Custom stats from other mods (via the API) live at the root of the same compound, keyed by
 * whatever string the contributor chooses -- so contributed counters ride the same persistence and
 * the same wire payload as the built-ins.
 */
public final class PlayerStatsAccess {
    public static final String ROOT_KEY = "luckystats";
    /** Pre-extraction root (when Lucky Stats lived inside Lucky Tools). Migrated on first access. */
    private static final String LEGACY_ROOT_KEY = "luckytools_stats";

    public static final String K_LUCKY_BLOCKS_BROKEN = "lucky_blocks_broken"; // CompoundTag (block_id -> Int count)
    public static final String K_PLAYTIME_TICKS = "playtime_ticks";           // Long
    public static final String K_INVASIONS = "invasions";                     // Int
    public static final String K_LUCK_SCORE_SUM = "luck_score_sum";           // Long (sum of @luck tiers captured via Mixin on each drop)
    public static final String K_LUCK_SCORE_COUNT = "luck_score_count";       // Int (count of drops contributing)
    public static final String K_BLESSED_BREAKS = "blessed_breaks";           // Int (rare tier > 0 count)
    public static final String K_CURSED_BREAKS = "cursed_breaks";             // Int (rare tier < 0 count)
    public static final String K_LUCK_PCT_RECENT = "luck_pct_recent";         // IntArray, ring buffer of the last LUCK_PCT_WINDOW percentiles (each scaled x1000 / permil)
    public static final String K_LUCK_PCT_PERMIL_SUM = "luck_pct_permil_sum"; // Long, cumulative sum of percentiles in permil since world start
    public static final String K_LUCK_PCT_COUNT = "luck_pct_count";           // Int, total drop count for the all-time average
    public static final String K_FUZE_FIRST_DONE = "fuze_first_done";         // Bool (skip the scripted first Fuze blockling break)
    /**
     * Int counter of "legendary drops" pushed by another mod (Lucky Tweaks bumps it via
     * {@link com.lwi.luckystats.api.LuckyStatsApi#incrementCounter} on each legendary drop). Lives
     * at the compound root like any contributed counter, so it rides the same persistence and wire
     * payload. Distinct from {@link #K_BLESSED_BREAKS} (Lucky Stats' own per-distribution jackpot
     * count): this is the modpack's curated "legendary drops" tally. Display only here.
     */
    public static final String K_LEGENDARY = "legendary";
    public static final int LUCK_PCT_WINDOW = 10;

    private PlayerStatsAccess() {}

    /**
     * Get the stats tag, creating it (and linking it into PersistentData) if it doesn't exist yet.
     * Transparently migrates the legacy compound from the Lucky Tools era the first time a player
     * with old data is seen (same inner keys, so all history is preserved).
     */
    public static CompoundTag get(Player player) {
        CompoundTag data = player.getPersistentData();
        if (!data.contains(ROOT_KEY) && data.contains(LEGACY_ROOT_KEY)) {
            data.put(ROOT_KEY, data.getCompound(LEGACY_ROOT_KEY));
            data.remove(LEGACY_ROOT_KEY);
        }
        CompoundTag stats = data.getCompound(ROOT_KEY);
        if (!data.contains(ROOT_KEY)) {
            data.put(ROOT_KEY, stats);
        }
        return stats;
    }

    public static void addLuckyBlockBroken(Player player, ResourceLocation blockId) {
        CompoundTag stats = get(player);
        CompoundTag broken = stats.getCompound(K_LUCKY_BLOCKS_BROKEN);
        if (!stats.contains(K_LUCKY_BLOCKS_BROKEN)) {
            stats.put(K_LUCKY_BLOCKS_BROKEN, broken);
        }
        String key = blockId.toString();
        broken.putInt(key, broken.getInt(key) + 1);
    }

    /**
     * Rarity cutoff for the "Legendary" / "Cursed" counters: only a drop whose tier occurs with
     * probability &le; this (within the broken block's own distribution at luck=0) is rare enough
     * to count. 0.03 covers genuine jackpot/disaster tiers while excluding everything else.
     */
    public static final double RARE_THRESHOLD = 0.03;

    /**
     * Called once per chosen drop. {@code tierProbability} is the chance of the drawn tier within
     * the block's distribution. Only rare tiers (&le; {@link #RARE_THRESHOLD}) bump the Legendary
     * (good) / Cursed (bad) counters, so they track jackpots/disasters rather than common drops.
     */
    public static void addLuckScore(Player player, int tier, double tierProbability) {
        CompoundTag stats = get(player);
        stats.putLong(K_LUCK_SCORE_SUM, stats.getLong(K_LUCK_SCORE_SUM) + tier);
        stats.putInt(K_LUCK_SCORE_COUNT, stats.getInt(K_LUCK_SCORE_COUNT) + 1);
        boolean rare = tierProbability <= RARE_THRESHOLD;
        // NOTE: cursed_breaks is no longer auto-counted from a negative tier here. The pack now marks
        // SELECTED cursed drops with the Elder Guardian curse sound, and Lucky Tweaks' CursedCounterMixin
        // counts cursed_breaks at the draw (curated cursed = the twin of the legendary system). The blessed
        // tally was likewise superseded by the "legendary" counter; it stays only as a dormant internal stat.
        if (rare && tier > 0) {
            stats.putInt(K_BLESSED_BREAKS, stats.getInt(K_BLESSED_BREAKS) + 1);
        }
    }

    /** Record a new drop percentile -- updates both the rolling window and the all-time totals. */
    public static void addLuckPercent(Player player, double percentile) {
        CompoundTag stats = get(player);
        int permil = (int) Math.round(Math.max(0.0, Math.min(1.0, percentile)) * 1000.0);
        // All-time cumulative.
        stats.putLong(K_LUCK_PCT_PERMIL_SUM, stats.getLong(K_LUCK_PCT_PERMIL_SUM) + permil);
        stats.putInt(K_LUCK_PCT_COUNT, stats.getInt(K_LUCK_PCT_COUNT) + 1);
        // Rolling window (last LUCK_PCT_WINDOW samples).
        int[] recent = stats.getIntArray(K_LUCK_PCT_RECENT);
        int n = recent.length;
        int[] next;
        if (n < LUCK_PCT_WINDOW) {
            next = new int[n + 1];
            System.arraycopy(recent, 0, next, 0, n);
            next[n] = permil;
        } else {
            next = new int[LUCK_PCT_WINDOW];
            System.arraycopy(recent, 1, next, 0, LUCK_PCT_WINDOW - 1);
            next[LUCK_PCT_WINDOW - 1] = permil;
        }
        stats.putIntArray(K_LUCK_PCT_RECENT, next);
    }

    /** Average percentile over the rolling window, as a 0..100 percent. Returns -1 if no samples yet. */
    public static double recentLuckPercent(CompoundTag stats) {
        int[] recent = stats.getIntArray(K_LUCK_PCT_RECENT);
        if (recent.length == 0) return -1;
        long sum = 0;
        for (int v : recent) sum += v;
        return (double) sum / recent.length / 10.0;
    }

    /** All-time average percentile, as a 0..100 percent. Returns -1 if no samples yet. */
    public static double allTimeLuckPercent(CompoundTag stats) {
        int count = stats.getInt(K_LUCK_PCT_COUNT);
        if (count <= 0) return -1;
        return (double) stats.getLong(K_LUCK_PCT_PERMIL_SUM) / count / 10.0;
    }

    public static void incrementPlaytime(Player player) {
        CompoundTag stats = get(player);
        stats.putLong(K_PLAYTIME_TICKS, stats.getLong(K_PLAYTIME_TICKS) + 1);
    }

    public static void addInvasion(Player player) {
        CompoundTag stats = get(player);
        stats.putInt(K_INVASIONS, stats.getInt(K_INVASIONS) + 1);
    }
}
