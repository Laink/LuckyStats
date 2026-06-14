package com.lwi.luckystats.client;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Contributed sections of the Lucky Stats screen (left column, below the built-in World/Combat
 * blocks). Registered through {@link com.lwi.luckystats.api.LuckyStatsClientApi}; a provider
 * returning null or no rows hides its section (e.g. Lucky Tools hides "Lucky Wand" until the
 * player has rolled once).
 */
public final class ScreenSections {
    public record Row(String label, String value) {}
    public record Section(String title, Function<CompoundTag, List<Row>> rows) {}

    private static final List<Section> ALL = new ArrayList<>();

    private ScreenSections() {}

    public static synchronized void register(String title, Function<CompoundTag, List<Row>> rows) {
        ALL.add(new Section(title, rows));
    }

    public static List<Section> all() {
        return new ArrayList<>(ALL);
    }
}
