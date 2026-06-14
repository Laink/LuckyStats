package com.lwi.luckystats.mixin;

import com.lwi.luckystats.util.PendingCompoundDraws;
import com.lwi.luckystats.util.PlayerStatsAccess;
import com.lwi.luckystats.util.StatsState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Capture each top-level drop selected by the Lucky Block mod, then compute a coherent
 * "luck percentile" from the full drops distribution of the broken block.
 *
 * <p><b>Why percentile, not raw tier?</b> Addons mix wildly different distributions: some have
 * only a sliver of neutral drops, others are 99% "miss", standard 5-tier addons sit around 70%
 * neutral. A raw tier average would unfairly penalise or reward players by block choice. The
 * percentile of the drawn tier inside the addon's own distribution normalises this: 50% = median
 * outcome for that block, regardless of which addon. Aggregated across breaks it converges to
 * ~50% for a statistically neutral player.
 *
 * <p>Breaks flagged deterministic through the API (e.g. Lucky Tools' Totem forcing an extreme
 * tier) are excluded -- a forced drop is not luck. Other mods may mixin this same class for their
 * own purposes (Lucky Tweaks injects the real block luck; Lucky Tools filters tiers for its
 * Totem); each mod keeps its own thread-local state, so they compose without coordination.
 */
@Mixin(targets = "mod.lucky.common.drop.DropEvaluatorKt", remap = false)
public class DropEvaluatorMixin {
    private static final Logger LOGGER = LoggerFactory.getLogger("luckystats");

    @Inject(
            method = "runRandomDrop(Ljava/util/List;ILmod/lucky/common/drop/DropContext;Z)V",
            at = @At("HEAD"),
            remap = false,
            require = 1
    )
    private static void luckystats_stashDropsList(
            List<?> drops,
            int blockLuck,
            @Coerce Object context,
            boolean showOutput,
            CallbackInfo ci) {
        // Most lucky blocks pass customDrops=null; the lucky mod then falls back to
        // LuckyRegistry.INSTANCE.getDrops().get(context.getSourceId()) inside runRandomDrop.
        // Replicate that same lookup so we get the same list it will actually use.
        List<?> actualDrops = drops;
        if (actualDrops == null || actualDrops.isEmpty()) {
            try {
                Object sourceId = context.getClass().getMethod("getSourceId").invoke(context);
                Class<?> registryCls = Class.forName("mod.lucky.common.LuckyRegistry");
                Object registry = registryCls.getField("INSTANCE").get(null);
                Object dropsMap = registryCls.getMethod("getDrops").invoke(registry);
                Object fallback = ((Map<?, ?>) dropsMap).get(sourceId);
                if (fallback instanceof List<?> listFallback) {
                    actualDrops = listFallback;
                }
            } catch (Throwable t) {
                LOGGER.warn("[mixin] LuckyRegistry fallback failed: {}", t.toString());
            }
        }
        StatsState.PENDING_DROPS.set(actualDrops);
    }

    @Inject(
            method = "runDrop(Lmod/lucky/common/drop/WeightedDrop;Lmod/lucky/common/drop/DropContext;Z)V",
            at = @At("HEAD"),
            remap = false,
            require = 0
    )
    private static void luckystats_runDropHead(
            @Coerce Object drop,
            @Coerce Object context,
            boolean showOutput,
            CallbackInfo ci) {
        int depth = StatsState.DEPTH.get() + 1;
        StatsState.DEPTH.set(depth);
        if (depth != 1) {
            return; // recursive sub-drop in a group, skip
        }
        Object dropsList = StatsState.PENDING_DROPS.get();
        StatsState.PENDING_DROPS.set(null); // consume so a sibling break doesn't re-use it

        try {
            int tier = (Integer) drop.getClass().getMethod("getLuck").invoke(drop);
            Object playerObj = context.getClass().getMethod("getPlayer").invoke(context);
            if (!(playerObj instanceof ServerPlayer player)) {
                return;
            }

            // ---- (0) Deterministic break (forced outcome, flagged via the API)? Skip luck stats. ----
            if (Boolean.TRUE.equals(StatsState.DETERMINISTIC.get())) {
                LOGGER.info("[mixin] deterministic break (tier={}) -> excluded from luck stats player={}",
                        tier, player.getName().getString());
                return;
            }

            BlockPos pos = extractPos(context);
            // Dimension-scope the compound deferral keys: same-XYZ fountains in two dimensions (one
            // player) must not collide. The inner break fires for the same player in the same dimension
            // as the outer spawn, so the breaking player's current dimension is the correct key.
            ResourceKey<Level> dim = player.level().dimension();

            // ---- (A) Inner break of a previously-deferred compound? ----
            // When a fountain spawned earlier, we recorded its outer (tier, pct) keyed at the
            // hidden LB's eventual position. If THIS drop fires there for the same player, we
            // apply the deferred stats now (= the player just threw the coin) and skip the
            // inner draw's own stats (always tier=0, no signal).
            if (pos != null) {
                PendingCompoundDraws.Entry pending = PendingCompoundDraws.peek(dim, pos);
                if (pending != null && pending.playerUUID().equals(player.getUUID())) {
                    PendingCompoundDraws.consume(dim, pos);
                    PlayerStatsAccess.addLuckScore(player, pending.tier(), pending.tierProbability());
                    PlayerStatsAccess.addLuckPercent(player, pending.percentile());
                    LOGGER.info("[mixin] compound applied at coin throw (outer tier={} pct={}% tierProb={}%) player={}",
                            pending.tier(), Math.round(pending.percentile() * 1000) / 10.0,
                            Math.round(pending.tierProbability() * 1000) / 10.0, player.getName().getString());
                    return;
                }
            }

            // ---- (B) Compound outer (fountain spawn)? ----
            // The outer drop contains a nested Lucky Block placement with a custom Drops NBT.
            // Defer the (tier, pct) to the inner break instead of applying now -- avoids spoiling
            // the reveal. The hidden LB is placed at posY-3 from this drop's position. If the inner
            // block never matches (different offset/shifted structure/another breaker/timeout), the
            // deferral is flushed on eviction so the outer draw is still counted.
            if (pos != null && isCompoundDrop(drop)) {
                DropAnalysis a = (dropsList instanceof Iterable<?> iter) ? analyze(iter, tier) : new DropAnalysis(0.5, 1.0);
                BlockPos innerPos = pos.below(3);
                PendingCompoundDraws.register(dim, innerPos, player.getUUID(), tier, a.percentile(), a.tierProbability());
                LOGGER.info("[mixin] compound outer deferred (tier={} pct={}% applies on coin throw) player={}",
                        tier, Math.round(a.percentile() * 1000) / 10.0, player.getName().getString());
                return;
            }

            // ---- (C) Normal drop ----
            if (dropsList instanceof Iterable<?> iter) {
                DropAnalysis a = analyze(iter, tier);
                PlayerStatsAccess.addLuckScore(player, tier, a.tierProbability());
                PlayerStatsAccess.addLuckPercent(player, a.percentile());
                LOGGER.info("[mixin] tier={} pct={}% tierProb={}% player={}",
                        tier, Math.round(a.percentile() * 1000) / 10.0,
                        Math.round(a.tierProbability() * 1000) / 10.0, player.getName().getString());
            } else {
                // No distribution available -- record the tier but treat it as non-rare.
                PlayerStatsAccess.addLuckScore(player, tier, 1.0);
                LOGGER.info("[mixin] tier={} (no drops list for percentile) player={}",
                        tier, player.getName().getString());
            }
        } catch (Throwable t) {
            LOGGER.warn("[mixin] reflection failed: {}", t.toString());
        }
    }

    /** Reflective extraction of {@code DropContext.getPos()}; returns null if not available. */
    private static BlockPos extractPos(Object context) {
        try {
            Object posObj = context.getClass().getMethod("getPos").invoke(context);
            if (posObj == null) return null;
            int x = (Integer) posObj.getClass().getMethod("getX").invoke(posObj);
            int y = (Integer) posObj.getClass().getMethod("getY").invoke(posObj);
            int z = (Integer) posObj.getClass().getMethod("getZ").invoke(posObj);
            return new BlockPos(x, y, z);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * True when {@code drop} contains a nested Lucky Block placement with a custom {@code Drops}
     * NBT override -- the "compound" pattern (wishing wells etc). Matched against the drop's
     * serialised toString, which the Lucky Block mod produces as a property string.
     */
    private static boolean isCompoundDrop(Object drop) {
        String s;
        try { s = drop.toString(); } catch (Throwable t) { return false; }
        if (s == null) return false;
        return s.contains("ID=lucky:") && s.contains("NBTTag=(Drops=");
    }

    @Inject(
            method = "runDrop(Lmod/lucky/common/drop/WeightedDrop;Lmod/lucky/common/drop/DropContext;Z)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private static void luckystats_runDropReturn(
            @Coerce Object drop,
            @Coerce Object context,
            boolean showOutput,
            CallbackInfo ci) {
        StatsState.DEPTH.set(Math.max(0, StatsState.DEPTH.get() - 1));
    }

    /** Result of analysing a drop within its distribution: its rank percentile and its tier's probability. */
    public record DropAnalysis(double percentile, double tierProbability) {}

    /**
     * Analyse {@code chosenTier} inside the drops list's tier distribution at block_luck=0:
     * <ul>
     *   <li><b>percentile</b> -- cumulative midpoint rank (median outcome = 0.5).</li>
     *   <li><b>tierProbability</b> -- the chance of the chosen tier occurring (its weight / total),
     *       used to decide whether the drop is rare enough to be "Legendary"/"Cursed".</li>
     * </ul>
     */
    private static DropAnalysis analyze(Iterable<?> dropsList, int chosenTier) {
        Map<Integer, Double> tierChance = new HashMap<>();
        double totalChance = 0;
        for (Object d : dropsList) {
            try {
                int t = (Integer) d.getClass().getMethod("getLuck").invoke(d);
                // WeightedDrop.chance is nullable: a drop with no @chance defaults to weight 1.0 in
                // the mod's chooseRandomDrop (verified in the decompiled bytecode). At block_luck=0
                // the mod's luck-distance term collapses to 1.0 for every drop, so the selection
                // weight is exactly this chance -- making (chance / total) the true tier probability.
                Object chanceObj = d.getClass().getMethod("getChance").invoke(d);
                double c = (chanceObj == null) ? 1.0 : ((Number) chanceObj).doubleValue();
                tierChance.merge(t, c, Double::sum);
                totalChance += c;
            } catch (Throwable ignored) {
                // Skip drops where reflection fails -- partial distribution is still useful.
            }
        }
        if (totalChance <= 0) {
            return new DropAnalysis(0.5, 1.0);
        }
        double cumLower = 0;
        double cumUpper = 0;
        double chosenProb = 0;
        for (Map.Entry<Integer, Double> e : tierChance.entrySet()) {
            double p = e.getValue() / totalChance;
            if (e.getKey() < chosenTier) {
                cumLower += p;
                cumUpper += p;
            } else if (e.getKey() == chosenTier) {
                cumUpper += p;
                chosenProb = p;
            }
        }
        // A chosen tier absent from the computed distribution (partial reflection failure, or a
        // tier shifted in by another mod's luck injection) must NOT read as probability 0 -- that
        // would spuriously count it as a Legendary/Cursed jackpot. Treat it as non-rare instead.
        if (chosenProb == 0) {
            chosenProb = 1.0;
        }
        return new DropAnalysis((cumLower + cumUpper) / 2.0, chosenProb);
    }
}
