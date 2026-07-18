package com.lwi.luckystats.client.hud;

import com.lwi.luckystats.util.PlayerStatsAccess;
import com.lwi.luckystats.util.StatsCollector;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * All HUD-pinnable Lucky Stats: the built-ins below plus anything contributed through
 * {@link com.lwi.luckystats.api.LuckyStatsClientApi#registerHudStat}. Each entry carries a
 * stable id (keys the JSON layout config), a user-facing label, a formatter that turns the
 * latest server payload into the rendered line (null = hide right now), and an optional
 * predicate hiding it from the HUD editor list (e.g. tool stats before first use).
 *
 * <p>An open registry rather than an enum so other mods can add entries; registration order is
 * display order. Register during client setup -- the layout config loads lazily on first use,
 * after every mod has registered.
 */
public final class HudStat {
    private static final Map<String, HudStat> REGISTRY = new LinkedHashMap<>();

    public final String id;
    public final String label;
    public final Function<CompoundTag, String> formatter;
    @Nullable public final Predicate<CompoundTag> hiddenInList;

    private HudStat(String id, String label, Function<CompoundTag, String> formatter,
                    @Nullable Predicate<CompoundTag> hiddenInList) {
        this.id = id;
        this.label = label;
        this.formatter = formatter;
        this.hiddenInList = hiddenInList;
    }

    public static synchronized HudStat register(String id, String label,
                                                Function<CompoundTag, String> formatter,
                                                @Nullable Predicate<CompoundTag> hiddenInList) {
        HudStat stat = new HudStat(id, label, formatter, hiddenInList);
        REGISTRY.put(id, stat);
        return stat;
    }

    /** All registered stats, in registration order. (Array for drop-in enum compatibility.) */
    public static HudStat[] values() {
        return REGISTRY.values().toArray(new HudStat[0]);
    }

    @Nullable
    public static HudStat byId(String id) {
        return REGISTRY.get(id);
    }

    /** True when the HUD editor should hide this entry right now (its feature was never used). */
    public boolean isHiddenInList(@Nullable CompoundTag data) {
        return hiddenInList != null && hiddenInList.test(data != null ? data : new CompoundTag());
    }

    // ---- Built-ins ----
    // Labels are lang KEYS (resolved by the display code via Language.getOrDefault, backwards
    // compatible with plain-text labels from contributors); formatters resolve their own key at
    // RENDER time (I18n.get), so a language switch takes effect on the next frame.
    static {
        register("day", "luckystats.stat.day", data -> I18n.get("luckystats.hud.day",
                data.getLong(StatsCollector.D_DAY), StatsCollector.formatMcTime(data.getLong(StatsCollector.D_TIME))), null);
        register("stage", "luckystats.stat.stage", data -> I18n.get("luckystats.hud.stage",
                capitalize(data.getString(StatsCollector.D_STAGE))), null);
        register("playtime", "luckystats.stat.playtime", data -> I18n.get("luckystats.hud.playtime",
                formatPlaytime(data.getLong(PlayerStatsAccess.K_PLAYTIME_TICKS))), null);
        register("invasions", "luckystats.stat.invasions", data -> I18n.get("luckystats.hud.invasions",
                data.getInt(PlayerStatsAccess.K_INVASIONS)), null);
        register("mob_kills", "luckystats.stat.mob_kills", data -> I18n.get("luckystats.hud.mob_kills",
                data.getInt(StatsCollector.D_MOB_KILLS)), null);
        register("total_broken", "luckystats.stat.total_broken", data -> I18n.get("luckystats.hud.total_broken",
                sumChildInts(data.getCompound(PlayerStatsAccess.K_LUCKY_BLOCKS_BROKEN))), null);
        register("avg_luck", "luckystats.stat.avg_luck", data -> {
            double pct = PlayerStatsAccess.recentLuckPercent(data);
            return I18n.get("luckystats.hud.avg_luck", pct >= 0 ? String.format("%.1f%%", pct) : "-");
        }, null);
        register("avg_luck_all", "luckystats.stat.avg_luck_all", data -> {
            double pct = PlayerStatsAccess.allTimeLuckPercent(data);
            return I18n.get("luckystats.hud.avg_luck_all", pct >= 0 ? String.format("%.1f%%", pct) : "-");
        }, null);
        register("cursed", "luckystats.stat.cursed", data -> I18n.get("luckystats.hud.cursed",
                data.getInt(PlayerStatsAccess.K_CURSED_BREAKS)), null);
        // Modpack "legendary drops" tally pushed by Lucky Tweaks (incrementCounter key "legendary").
        // The obsolete native "blessed" line (per-distribution jackpot count, K_BLESSED_BREAKS) was
        // removed from the HUD and the stats screen in 1.0.3; its counter is still incremented/persisted
        // but no longer displayed anywhere. Persisted "blessed" entries in a player's HUD layout become
        // orphaned (kept verbatim, never rendered) — see HudConfig.load.
        register("legendary_drops", "luckystats.stat.legendary", data -> I18n.get("luckystats.hud.legendary",
                data.getInt(PlayerStatsAccess.K_LEGENDARY)), null);
    }

    // ---- Formatting helpers (public: contributors' lambdas may reuse them) ----

    public static String capitalize(String s) {
        if (s == null || s.isEmpty()) return "?";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String formatPlaytime(long ticks) {
        long sec = ticks / 20;
        long h = sec / 3600;
        long m = (sec % 3600) / 60;
        return h > 0 ? (h + "h " + m + "m " + (sec % 60) + "s") : (m + "m " + (sec % 60) + "s");
    }

    public static String signed(long v) {
        return v > 0 ? "+" + v : String.valueOf(v);
    }

    public static String signed1f(double v) {
        return v > 0 ? String.format("+%.1f", v) : String.format("%.1f", v);
    }

    public static int sumChildInts(CompoundTag tag) {
        int total = 0;
        for (String k : tag.getAllKeys()) {
            total += tag.getInt(k);
        }
        return total;
    }

    /** Snapshot list used by UI code that prefers a List. */
    public static List<HudStat> all() {
        return new ArrayList<>(REGISTRY.values());
    }
}
