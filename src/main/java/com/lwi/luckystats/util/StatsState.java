package com.lwi.luckystats.util;

/**
 * Per-thread state used by {@code mixin.DropEvaluatorMixin} to track outer vs nested
 * {@code runDrop} calls within a single lucky-block break, plus the deterministic-break flag.
 *
 * <p>Reset at the start of every break by {@code StatsEvents} (HIGHEST priority). Without that
 * reset, an exception thrown during a sub-drop would leave {@link #DEPTH} permanently
 * incremented, silently dropping the mixin hook for every subsequent break.
 */
public final class StatsState {
    /** Nesting depth of currently-executing {@code runDrop} calls on this thread. */
    public static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);
    /** The drops list captured at {@code runRandomDrop} HEAD, consumed at outer {@code runDrop} HEAD. */
    public static final ThreadLocal<Object> PENDING_DROPS = ThreadLocal.withInitial(() -> null);
    /**
     * True when another mod declared the CURRENT break deterministic (a forced outcome -- e.g.
     * Lucky Tools' Totem boost/curse): the drop is not luck, so it must be excluded from the luck
     * stats. Set through {@link com.lwi.luckystats.api.LuckyStatsApi#markBreakDeterministic()}.
     */
    public static final ThreadLocal<Boolean> DETERMINISTIC = ThreadLocal.withInitial(() -> false);

    private StatsState() {}

    /** Clear all per-thread tracking state. Called before each lucky-block break. */
    public static void reset() {
        DEPTH.set(0);
        PENDING_DROPS.set(null);
        DETERMINISTIC.set(false);
    }
}
