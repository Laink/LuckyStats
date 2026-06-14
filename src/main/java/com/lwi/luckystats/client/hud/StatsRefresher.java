package com.lwi.luckystats.client.hud;

import com.lwi.luckystats.LuckyStatsMod;
import com.lwi.luckystats.net.NetworkHandler;
import com.lwi.luckystats.net.RequestStatsPacket;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * While at least one HUD stat is pinned and the player is in a level, request the
 * server stats every 20 ticks (1 s) so the Playtime counter ticks smoothly.
 */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID, value = Dist.CLIENT)
public class StatsRefresher {
    private static final int INTERVAL_TICKS = 20;
    private static int counter = 0;
    private static boolean wasInGame = false;

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            counter = 0;
            wasInGame = false;
            return;
        }
        // First tick after entering the world -- immediate pull so the HUD isn't blank.
        if (!wasInGame) {
            wasInGame = true;
            if (HudConfig.get().anyEnabled()) {
                NetworkHandler.CHANNEL.sendToServer(new RequestStatsPacket());
            }
            counter = 0;
            return;
        }
        if (!HudConfig.get().anyEnabled()) {
            return;
        }
        if (++counter % INTERVAL_TICKS != 0) {
            return;
        }
        NetworkHandler.CHANNEL.sendToServer(new RequestStatsPacket());
    }
}
