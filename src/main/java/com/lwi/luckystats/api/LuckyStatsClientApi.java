package com.lwi.luckystats.api;

import com.lwi.luckystats.client.ScreenSections;
import com.lwi.luckystats.client.hud.HudStat;
import net.minecraft.nbt.CompoundTag;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * Public CLIENT-side API of Lucky Stats: register HUD lines and stats-screen sections for your
 * own stats (typically the custom keys you feed through {@link LuckyStatsApi}). Register during
 * client setup (before any world is joined); entries appear in the HUD editor and the stats
 * screen automatically. The {@code data} passed to formatters is the full stats payload synced
 * from the server (built-ins + every contributor's keys).
 */
public final class LuckyStatsClientApi {
    private LuckyStatsClientApi() {}

    /**
     * Register a pinnable HUD stat. {@code formatter} turns the stats payload into the rendered
     * line (return null to hide the line right now); {@code id} must be unique and stable (it
     * keys the user's saved HUD layout).
     */
    public static void registerHudStat(String id, String label, Function<CompoundTag, String> formatter) {
        HudStat.register(id, label, formatter, null);
    }

    /**
     * Same, with a visibility predicate for the HUD EDITOR list: while {@code hiddenInList} is
     * true the stat doesn't appear among the pinnable entries (e.g. hide Wand stats until the
     * player has used a Wand).
     */
    public static void registerHudStat(String id, String label, Function<CompoundTag, String> formatter,
                                       Predicate<CompoundTag> hiddenInList) {
        HudStat.register(id, label, formatter, hiddenInList);
    }

    /**
     * Register a section on the Lucky Stats screen (left column, below the built-ins). The
     * provider maps the stats payload to label/value rows; return null or an empty list to hide
     * the whole section (e.g. while its feature was never used).
     */
    public static void registerScreenSection(String title, Function<CompoundTag, List<ScreenSections.Row>> rows) {
        ScreenSections.register(title, rows);
    }

    /**
     * Same, with an {@code order} that sorts contributors sharing a title (lower renders first). Use a
     * high order for a summary row that sums the others -- e.g. Lucky Tweaks' "Total chance" sits below
     * the malus/temporary/permanent rows the other mods add to the "Luck" section.
     */
    public static void registerScreenSection(String title, int order, Function<CompoundTag, List<ScreenSections.Row>> rows) {
        ScreenSections.register(title, order, rows);
    }
}
