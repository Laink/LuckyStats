package com.lwi.luckystats.client;

import com.lwi.luckystats.LuckyStatsMod;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Clears the client-side stats cache when leaving a world, so the Lucky Stats screen/HUD cannot briefly
 * show a previous world's numbers before the next refresh arrives. {@link ClientStatsCache} is a static
 * singleton, so without this its last payload would persist across worlds for the whole game session.
 */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID, value = Dist.CLIENT)
public final class ClientLifecycleEvents {
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientStatsCache.clear();
    }

    private ClientLifecycleEvents() {}
}
