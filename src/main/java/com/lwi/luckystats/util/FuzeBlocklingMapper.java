package com.lwi.luckystats.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Special-case stats integration for Fuze Relics' Lucky Blockling
 * ({@code fuze_relics:lucky_blockling}). It doesn't use the Lucky Block mod's drop
 * pipeline at all — it has its own MCreator-generated procedure that switches over a
 * per-player {@code playerLuck} value (1..22) stored in a Forge capability. So our
 * regular {@code DropEvaluatorMixin} can't see these breaks. We instead read the
 * upcoming outcome here (the procedure rolls the NEXT value at the end of the run,
 * so {@code playerLuck} at break time is the outcome about to fire), map it to a
 * tier, and push it into the same stats pipeline as the rest of the Lucky Blocks.
 *
 * <p>Default {@code playerLuck} = 14.0 (verified in {@code FuzeRelicsModVariables}),
 * which is the "Blindness + 7 zombies" branch — that's why the first break of this
 * block always feels scripted-bad.
 *
 * <p>All 22 outcomes have equal 1/22 probability after the first break.
 */
public final class FuzeBlocklingMapper {
    public static final String BLOCK_ID = "fuze_relics:lucky_blockling";
    private static final Logger LOGGER = LoggerFactory.getLogger("luckystats");

    /** Outcome (rdmm 1..22) -> tier (-3..+3). Designer-tiered 2026-06-12 (pack author's judgment),
     *  descriptions verified against the decompiled procedure. */
    private static final Map<Integer, Integer> OUTCOME_TIER = new HashMap<>();
    static {
        OUTCOME_TIER.put(1, 0);   // 3x3x3 water cube + submarine
        OUTCOME_TIER.put(2, +3);  // grappling hook
        OUTCOME_TIER.put(3, -2);  // crocodile egg + 3 hostile crocs
        OUTCOME_TIER.put(4, +1);  // cannon + 16 TNT (the cannon outweighs the danger)
        OUTCOME_TIER.put(5, -1);  // 4 buckets + 5 slugs
        OUTCOME_TIER.put(6, 0);   // water gun
        OUTCOME_TIER.put(7, +3);  // enchanted elytra + 5 capacity bottles
        OUTCOME_TIER.put(8, +1);  // care-package supply drop (pack replaces the auto-drop with the
                                  // remote item via KubeJS; no nether star -- that was a misread)
        OUTCOME_TIER.put(9, +1);  // drone + remote control (kept, not re-tiered by designer)
        OUTCOME_TIER.put(10, 0);  // "chantier" structure place
        OUTCOME_TIER.put(11, 0);  // shower + soap items
        OUTCOME_TIER.put(12, -3); // Burger Boss spawn + knockback
        OUTCOME_TIER.put(13, +2); // pulsion chestplate (suppressed pack-side; tier matters standalone)
        OUTCOME_TIER.put(14, -3); // Blindness 30s + 7 zombies
        OUTCOME_TIER.put(15, +2); // bazooka + 16 rockets
        OUTCOME_TIER.put(16, +1); // king cake block ("galette des rois", a Fuze item)
        OUTCOME_TIER.put(17, +3); // nether portal gun
        OUTCOME_TIER.put(18, -1); // 50/50 fireball-from-sky vs chest satellite + telescope
        OUTCOME_TIER.put(19, +2); // Didier lucky block entity (another lucky block)
        OUTCOME_TIER.put(20, +2); // Tuny + 16 blue cord
        OUTCOME_TIER.put(21, +3); // jetpack chestplate
        OUTCOME_TIER.put(22, -1); // spyglass crossbow
    }

    /** Outcome -> percentile (0..1). Precomputed as midpoint cumulative within the tier ordering. */
    private static final Map<Integer, Double> OUTCOME_PERCENTILE;
    /** Outcome -> probability of its tier (outcomes are equiprobable, so = tier count / 22). */
    private static final Map<Integer, Double> OUTCOME_TIER_PROBABILITY;
    static {
        Map<Integer, List<Integer>> tierToOutcomes = new TreeMap<>();
        OUTCOME_TIER.forEach((outcome, tier) ->
                tierToOutcomes.computeIfAbsent(tier, k -> new ArrayList<>()).add(outcome));
        Map<Integer, Double> pcts = new HashMap<>();
        Map<Integer, Double> probs = new HashMap<>();
        int cumulative = 0;
        int total = OUTCOME_TIER.size();
        for (Map.Entry<Integer, List<Integer>> entry : tierToOutcomes.entrySet()) {
            int groupSize = entry.getValue().size();
            double mid = (cumulative + groupSize / 2.0) / total;
            double tierProb = (double) groupSize / total;
            for (int outcome : entry.getValue()) {
                pcts.put(outcome, mid);
                probs.put(outcome, tierProb);
            }
            cumulative += groupSize;
        }
        OUTCOME_PERCENTILE = pcts;
        OUTCOME_TIER_PROBABILITY = probs;
    }

    private static volatile boolean fuzeChecked = false;
    private static volatile Capability<?> fuzeCapability = null;

    private FuzeBlocklingMapper() {}

    /** Called from {@code StatsTracker.onLuckyBlockBreak} when the broken block is the Fuze blockling. */
    public static void handle(ServerPlayer player) {
        // The very first break for any given player is always the scripted "default=14" outcome
        // (Blindness + 7 zombies). It's not a random roll, so we don't count it as luck -- we
        // only flip the flag and bail out. Every subsequent break is genuinely random.
        CompoundTag stats = PlayerStatsAccess.get(player);
        if (!stats.getBoolean(PlayerStatsAccess.K_FUZE_FIRST_DONE)) {
            stats.putBoolean(PlayerStatsAccess.K_FUZE_FIRST_DONE, true);
            LOGGER.info("[fuze] first break for {} (scripted outcome 14, excluded from luck %)",
                    player.getName().getString());
            return;
        }
        int outcome = readPlayerLuck(player);
        if (outcome < 1 || outcome > 22) {
            return;
        }
        // Stats only: classify the (genuinely random) outcome. Any pack-specific balancing of Fuze
        // outcomes belongs in the modpack (e.g. KubeJS), not in this mod, so a standalone install never
        // silently rewrites another mod's loot.
        int tier = OUTCOME_TIER.getOrDefault(outcome, 0);
        double percentile = OUTCOME_PERCENTILE.getOrDefault(outcome, 0.5);
        double tierProbability = OUTCOME_TIER_PROBABILITY.getOrDefault(outcome, 1.0);
        PlayerStatsAccess.addLuckScore(player, tier, tierProbability);
        PlayerStatsAccess.addLuckPercent(player, percentile);
        LOGGER.info("[fuze] outcome={} tier={} pct={}% tierProb={}% player={}",
                outcome, tier, Math.round(percentile * 1000) / 10.0,
                Math.round(tierProbability * 1000) / 10.0, player.getName().getString());
    }

    /** Returns playerLuck (1..22) for the upcoming Fuze break, or -1 if unavailable. */
    private static int readPlayerLuck(ServerPlayer player) {
        Capability<?> cap = getFuzeCapability();
        if (cap == null) {
            return -1;
        }
        try {
            LazyOptional<?> lazyOpt = player.getCapability(cap);
            Object vars = lazyOpt.resolve().orElse(null);
            if (vars == null) {
                return -1;
            }
            Field luckField = vars.getClass().getField("playerLuck");
            Object value = luckField.get(vars);
            if (value instanceof Number n) {
                return n.intValue();
            }
            return -1;
        } catch (Throwable t) {
            return -1;
        }
    }

    private static Capability<?> getFuzeCapability() {
        if (!fuzeChecked) {
            synchronized (FuzeBlocklingMapper.class) {
                if (!fuzeChecked) {
                    fuzeChecked = true;
                    try {
                        Class<?> cls = Class.forName("net.mcreator.fuzerelics.network.FuzeRelicsModVariables");
                        Field f = cls.getField("PLAYER_VARIABLES_CAPABILITY");
                        fuzeCapability = (Capability<?>) f.get(null);
                        LOGGER.info("[fuze] capability discovered, will start tracking blockling outcomes");
                    } catch (Throwable t) {
                        LOGGER.info("[fuze] capability not found ({}), blockling outcomes will be skipped", t.toString());
                    }
                }
            }
        }
        return fuzeCapability;
    }
}
