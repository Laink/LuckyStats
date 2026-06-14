package com.lwi.luckystats.api;

import com.lwi.luckystats.util.PlayerStatsAccess;
import com.lwi.luckystats.util.StatsState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/**
 * Public server-side API of Lucky Stats. Stable entry points for packs and other mods; everything
 * else in this jar is internal and may change between versions.
 *
 * <p>Custom stats live at the root of the same per-player compound as the built-ins, so they ride
 * the same persistence (per-world, survives death/End-return) and the same wire payload that the
 * HUD and the stats screen render. Use namespaced-ish keys ("mymod_thing") to avoid collisions.
 * Pair them with {@link LuckyStatsClientApi} registrations to actually display them.
 */
public final class LuckyStatsApi {
    private LuckyStatsApi() {}

    /** Add {@code amount} to the int counter stored under {@code key} (creating it at 0). */
    public static void incrementCounter(Player player, String key, int amount) {
        CompoundTag stats = PlayerStatsAccess.get(player);
        stats.putInt(key, stats.getInt(key) + amount);
    }

    /** Add {@code amount} to the long accumulator stored under {@code key} (creating it at 0). */
    public static void addToLong(Player player, String key, long amount) {
        CompoundTag stats = PlayerStatsAccess.get(player);
        stats.putLong(key, stats.getLong(key) + amount);
    }

    /** The player's live stats compound (built-ins + every contributor's custom keys). */
    public static CompoundTag getStats(Player player) {
        return PlayerStatsAccess.get(player);
    }

    /**
     * Feed a drop score from an outcome engine OUTSIDE the Lucky Block drop pipeline (e.g. a
     * lucky-block lookalike whose outcomes a pack script controls). {@code tier} is the drop's
     * quality on the -3..+3 scale, {@code tierProbability} the chance of that tier within the
     * block's own distribution (drives the Legendary/Cursed counters), {@code percentile} the
     * drop's cumulative rank in that distribution (0..1, median = 0.5).
     */
    public static void recordDrop(ServerPlayer player, int tier, double tierProbability, double percentile) {
        PlayerStatsAccess.addLuckScore(player, tier, tierProbability);
        PlayerStatsAccess.addLuckPercent(player, percentile);
    }

    /**
     * Declare the lucky-block break currently being processed on this thread DETERMINISTIC (a
     * forced outcome -- e.g. Lucky Tools' Totem boost/curse): its drop will be excluded from the
     * luck statistics, because a forced drop is not luck. Call from a
     * {@code BlockEvent.BreakEvent} handler at priority HIGH or below (Lucky Stats resets the
     * break state at HIGHEST).
     */
    public static void markBreakDeterministic() {
        StatsState.DETERMINISTIC.set(true);
    }
}
