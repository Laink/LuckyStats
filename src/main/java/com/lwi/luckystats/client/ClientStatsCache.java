package com.lwi.luckystats.client;

import net.minecraft.nbt.CompoundTag;

import javax.annotation.Nullable;

/** Client-side singleton holding the latest stats payload received from the server. */
public final class ClientStatsCache {
    @Nullable private static CompoundTag latest;

    private ClientStatsCache() {}

    public static void set(@Nullable CompoundTag payload) {
        latest = payload;
    }

    @Nullable public static CompoundTag get() {
        return latest;
    }

    public static void clear() {
        latest = null;
    }
}
