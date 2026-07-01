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
    public static final String D_TIME = "derived_time";
    public static final String D_STAGE = "derived_stage";
    public static final String D_MOB_KILLS = "derived_mob_kills";

    private StatsCollector() {}

    public static CompoundTag collect(ServerPlayer player) {
        CompoundTag payload = PlayerStatsAccess.get(player).copy();
        ServerLevel overworld = player.getServer() != null ? player.getServer().overworld() : null;
        long dayTime = overworld != null ? overworld.getDayTime() : 0L;
        payload.putLong(D_DAY, dayTime / 24000L + 1L);   // 1-indexed: a new world starts at "Day 1"
        payload.putLong(D_TIME, dayTime % 24000L);       // time-of-day in ticks (0 = 06:00)
        payload.putString(D_STAGE, MajruszStageProbe.getCurrentStage());
        int mobKills = player.getStats().getValue(Stats.CUSTOM.get(Stats.MOB_KILLS));
        payload.putInt(D_MOB_KILLS, mobKills);
        return payload;
    }

    /** Minecraft overworld time-of-day ticks (0 = 06:00) to a 24-hour "HH:MM" clock string, snapped to
     *  5-minute steps so the displayed time only changes about every 4 seconds (not every second). */
    public static String formatMcTime(long timeTicks) {
        long tod = ((timeTicks % 24000L) + 24000L) % 24000L;
        int hour = (int) ((tod / 1000L + 6L) % 24L);
        int minute = (int) ((tod % 1000L) * 60L / 1000L);
        minute = (minute / 5) * 5;   // snap down to the nearest 5 minutes
        return String.format("%02d:%02d", hour, minute);
    }
}
