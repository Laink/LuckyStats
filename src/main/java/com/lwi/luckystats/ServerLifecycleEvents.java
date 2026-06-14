package com.lwi.luckystats;

import com.lwi.luckystats.util.PendingCompoundDraws;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Clears the transient deferred-compound buffer when a server (re)starts. In singleplayer the
 * integrated server shares the game's JVM, so without this a deferral left over from one world
 * (quitting between a fountain spawn and its coin throw) would survive into the next world.
 * Dimension changes do NOT fire this event, so per-world state is untouched mid-session.
 */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID)
public final class ServerLifecycleEvents {
    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        PendingCompoundDraws.clearAll();
    }

    private ServerLifecycleEvents() {}
}
