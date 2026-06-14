package com.lwi.luckystats.client;

import com.lwi.luckystats.LuckyStatsMod;
import com.lwi.luckystats.client.hud.HudEditScreen;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Reacts to the user-bound keys (Lucky Stats / HUD edit). */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID, value = Dist.CLIENT)
public final class KeyHandler {
    private KeyHandler() {}

    @SubscribeEvent
    public static void onKey(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen != null || mc.player == null) {
            return;
        }
        while (KeyBindings.OPEN_STATS.consumeClick()) {
            mc.setScreen(new LuckyStatsScreen());
        }
        while (KeyBindings.OPEN_HUD_EDIT.consumeClick()) {
            mc.setScreen(new HudEditScreen());
        }
    }
}
