package com.lwi.luckystats.client;

import com.lwi.luckystats.LuckyStatsMod;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Registers user-rebindable key mappings. */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class KeyBindings {
    public static final KeyMapping OPEN_STATS = new KeyMapping(
            "key.luckystats.open_stats",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_L,
            "key.categories.luckystats"
    );

    public static final KeyMapping OPEN_HUD_EDIT = new KeyMapping(
            "key.luckystats.open_hud_edit",
            KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM,
            InputConstants.UNKNOWN.getValue(),
            "key.categories.luckystats"
    );

    private KeyBindings() {}

    @SubscribeEvent
    public static void onRegister(RegisterKeyMappingsEvent event) {
        event.register(OPEN_STATS);
        event.register(OPEN_HUD_EDIT);
    }
}
