package com.lwi.luckystats.util;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

/**
 * Builds the wire payload the server sends to the client when it asks for its stats.
 * Combines the stored counters (lucky blocks, playtime, wand rolls, invasions) with
 * stats derived at send-time (current day, current game stage, vanilla mob kills).
 */
public final class StatsCollector {
    public static final String D_DAY = "derived_day";
    public static final String D_STAGE = "derived_stage";
    public static final String D_MOB_KILLS = "derived_mob_kills";

    private StatsCollector() {}

    public static CompoundTag collect(ServerPlayer player) {
        CompoundTag payload = PlayerStatsAccess.get(player).copy();
        ServerLevel overworld = player.getServer() != null ? player.getServer().overworld() : null;
        long day = overworld != null ? overworld.getDayTime() / 24000L : 0L;
        payload.putLong(D_DAY, day);
        payload.putString(D_STAGE, MajruszStageProbe.getCurrentStage());
        int mobKills = player.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS));
        payload.putInt(D_MOB_KILLS, mobKills);
        return payload;
    }
}
