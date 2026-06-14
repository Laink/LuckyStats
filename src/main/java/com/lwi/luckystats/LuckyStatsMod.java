package com.lwi.luckystats;

import com.lwi.luckystats.net.NetworkHandler;
import com.lwi.luckystats.util.PendingCompoundDraws;
import com.lwi.luckystats.util.PlayerStatsAccess;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

/**
 * Lucky Stats - per-player luck statistics for the Lucky Block mod.
 *
 * <p>Tracks every lucky block a player breaks and scores each drop within its block's OWN
 * distribution (see {@code mixin.DropEvaluatorMixin}): average luck percentile (rolling and
 * all-time), legendary/cursed jackpot counters, per-block-type break counts, playtime, and
 * optional integrations (PureSuffering invasions, Majrusz game stage, Fuze Relics blockling).
 * Everything is rendered by a pause-menu stats screen and a fully movable HUD.
 *
 * <p><b>Open API</b>: {@link com.lwi.luckystats.api.LuckyStatsApi} lets any mod push custom
 * counters and feed drop scores from its own outcome engine, and
 * {@link com.lwi.luckystats.api.LuckyStatsClientApi} lets it register HUD lines and stats-screen
 * sections (that's how Lucky Tools contributes its Wand stats).
 */
@Mod(LuckyStatsMod.MODID)
public final class LuckyStatsMod {
    /** Mod id. Must match {@code mod_id} in gradle.properties. */
    public static final String MODID = "luckystats";
    public static final Logger LOGGER = LogUtils.getLogger();

    public LuckyStatsMod() {
        NetworkHandler.register();
        // Fallback for abandoned compound (fountain) deferrals: when a pending outer draw is evicted
        // (its inner block never broke at the expected spot, or it expired) we still count the outer
        // draw against its owner instead of silently losing the stat. Resolved to the online player
        // via the running server; offline owners are an accepted rare loss.
        PendingCompoundDraws.setFlushSink(LuckyStatsMod::flushCompoundDraw);
        LOGGER.info("Lucky Stats loaded.");
    }

    private static void flushCompoundDraw(PendingCompoundDraws.Entry e) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null) {
            return;
        }
        ServerPlayer owner = server.getPlayerList().getPlayer(e.playerUUID());
        if (owner == null) {
            return; // owner offline: the deferred outer draw can't be attributed, drop it
        }
        PlayerStatsAccess.addLuckScore(owner, e.tier(), e.tierProbability());
        PlayerStatsAccess.addLuckPercent(owner, e.percentile());
    }
}
