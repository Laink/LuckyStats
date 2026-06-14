package com.lwi.luckystats.util;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * "Compound" lucky-block drops (e.g. Pink LB's wishing wells) spawn a structure plus a hidden
 * Lucky Block 3 blocks below, with a custom NBT drops pool. The outer drop carries the actual
 * luck signal (which inner pool gets used), but applying its stats at spawn time spoils the
 * reveal — the player sees the luck % jump before they've even thrown the coin.
 *
 * <p>This map defers the outer's (tier, percentile) until the hidden LB's break fires the
 * mixin at the same position. At that point the deferred stats are applied and the inner draw
 * is skipped (it's always tier=0 anyway and adds no useful signal).
 *
 * <p>Entries auto-expire after 5 minutes to prevent leaking memory for fountains the player
 * never interacts with. An entry that is evicted (expired, or overwritten by a new fountain at
 * the same key) WITHOUT having been consumed is handed to {@link #flushSink} so the outer draw
 * is still counted instead of silently lost — the fallback for any compound whose inner block
 * does not match the hardcoded {@code below(3)} layout, was broken by another player, or whose
 * coin was never thrown in time (audit LUCK-02). Consuming an entry never flushes it (the inner
 * break applies it directly).
 */
public final class PendingCompoundDraws {
    public record Entry(UUID playerUUID, int tier, double percentile, double tierProbability, long expiryNanos) {}

    // Key by (dimension, position): a raw BlockPos is dimensionless, so two same-XYZ compound fountains in
    // different dimensions (one player) would overwrite/consume each other's deferred entry and apply the
    // wrong reveal's stats. Pairing the position with its level's ResourceKey keeps them distinct.
    private record Key(ResourceKey<Level> dim, BlockPos pos) {}

    private static final Map<Key, Entry> PENDING = new HashMap<>();
    private static final long TTL_NANOS = 5L * 60 * 1_000_000_000L; // 5 min

    /** Sink invoked with any entry evicted (expired/overwritten) before it was consumed, to count it late. */
    private static volatile Consumer<Entry> flushSink = null;

    /** Install the fallback sink that counts an abandoned outer draw (set once at mod init). */
    public static void setFlushSink(Consumer<Entry> sink) {
        flushSink = sink;
    }

    /** Register an outer drop's stats to apply when the inner LB at {@code innerPos} fires. */
    public static void register(ResourceKey<Level> dim, BlockPos innerPos, UUID playerUUID, int tier, double percentile, double tierProbability) {
        cleanup();
        Entry displaced = PENDING.put(new Key(dim, innerPos.immutable()),
                new Entry(playerUUID, tier, percentile, tierProbability, System.nanoTime() + TTL_NANOS));
        // A still-pending entry at this exact key is being overwritten by a new fountain: its inner block
        // was never broken, so flush it instead of dropping its stat.
        if (displaced != null) {
            flush(displaced);
        }
    }

    /** Inspect a pending entry at {@code pos} (in {@code dim}) without removing it. */
    public static Entry peek(ResourceKey<Level> dim, BlockPos pos) {
        cleanup();
        return PENDING.get(new Key(dim, pos));
    }

    /**
     * Remove and return the entry at {@code pos} (in {@code dim}), or null. Used by the inner-break path,
     * which applies the stats itself — so this does NOT flush (flushing would double-count).
     */
    public static Entry consume(ResourceKey<Level> dim, BlockPos pos) {
        cleanup();
        return PENDING.remove(new Key(dim, pos));
    }

    /** Drop all pending deferrals WITHOUT flushing -- used on world change, they belong to the old world. */
    public static void clearAll() {
        PENDING.clear();
    }

    private static void cleanup() {
        long now = System.nanoTime();
        Iterator<Map.Entry<Key, Entry>> it = PENDING.entrySet().iterator();
        while (it.hasNext()) {
            Entry e = it.next().getValue();
            if (e.expiryNanos() < now) {
                it.remove();
                // Expired without the inner block ever being broken: count the outer draw now (fallback).
                flush(e);
            }
        }
    }

    private static void flush(Entry e) {
        Consumer<Entry> sink = flushSink;
        if (sink != null) {
            sink.accept(e);
        }
    }

    private PendingCompoundDraws() {}
}
