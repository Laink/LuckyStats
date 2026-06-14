package com.lwi.luckystats;

import com.lwi.luckystats.util.FuzeBlocklingMapper;
import com.lwi.luckystats.util.LuckyBlocks;
import com.lwi.luckystats.util.PlayerStatsAccess;
import com.lwi.luckystats.util.StatsState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Server-side event hooks that accumulate per-player Lucky stats into the player's
 * PersistentData (see {@link PlayerStatsAccess}).
 */
@Mod.EventBusSubscriber(modid = LuckyStatsMod.MODID)
public final class StatsEvents {
    private static final Logger LOGGER = LoggerFactory.getLogger("luckystats");

    private StatsEvents() {}

    /**
     * Reset the per-thread mixin state at the very start of every lucky-block break (HIGHEST):
     * if a previous drop threw an exception, {@code DEPTH} could be stuck above zero and every
     * later break would be silently skipped. Other mods marking the break deterministic (Lucky
     * Tools' Totem) do so at HIGH or below, i.e. after this reset.
     */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onBreakReset(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        if (!LuckyBlocks.isLuckyBlock(event.getState())) {
            return;
        }
        StatsState.reset();
    }

    /**
     * Count the break itself. Default priority: a break cancelled earlier (e.g. Lucky Tools'
     * Hammer sacrifice, which destroys the block with no drop) never reaches this handler, so it
     * is not counted -- a sacrifice isn't a lucky draw. Creative breaks don't trigger the drop
     * pipeline either, so counting them would inflate the totals with no-drop events.
     */
    @SubscribeEvent
    public static void onLuckyBlockBreak(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        if (!LuckyBlocks.isLuckyBlock(event.getState())) {
            return;
        }
        Player player = event.getPlayer();
        if (player == null || player.isCreative()) {
            return;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(event.getState().getBlock());
        if (id == null) {
            return;
        }
        PlayerStatsAccess.addLuckyBlockBroken(player, id);
        LOGGER.info("[break] {} broke {}", player.getName().getString(), id);
    }

    /**
     * Fuze blockling luck stats, at LOW priority: the blockling bypasses the Lucky Block drop
     * pipeline (own procedure engine), so the drop mixin can't see it. Its upcoming outcome sits
     * in the Fuze {@code playerLuck} capability -- which pack scripts (KubeJS, NORMAL priority)
     * may REWRITE (weighted rolls, nerfs, luck biasing). Reading at LOW records what the player
     * will actually receive. Cancelled breaks never reach LOW listeners; deterministic breaks
     * (Totem boost/curse, flagged through the API) are excluded like in the mixin.
     */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onFuzeBlocklingBreakLate(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel)) {
            return;
        }
        if (!(event.getPlayer() instanceof ServerPlayer sp) || sp.isCreative()) {
            return;
        }
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(event.getState().getBlock());
        if (id == null || !FuzeBlocklingMapper.BLOCK_ID.equals(id.toString())) {
            return;
        }
        if (StatsState.DETERMINISTIC.get()) {
            return; // forced extreme outcome -> not luck, skip stats
        }
        FuzeBlocklingMapper.handle(sp);
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        PlayerStatsAccess.incrementPlaytime(player);
    }

    /**
     * Carry the Lucky stats across a player CLONE. The player entity is recreated on death respawn
     * AND on returning from the End after the dragon (the credits trigger a respawn into the
     * overworld), and {@code getPersistentData()} is NOT copied onto the new entity by default --
     * without this, all Lucky stats reset to zero. Copies the legacy (pre-extraction) compound too
     * so un-migrated old worlds don't lose history on their first death.
     */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag root = event.getOriginal().getPersistentData().getCompound(PlayerStatsAccess.ROOT_KEY);
        if (!root.isEmpty()) {
            event.getEntity().getPersistentData().put(PlayerStatsAccess.ROOT_KEY, root.copy());
        } else {
            // Un-migrated old world: carry the legacy compound so the first post-death access can
            // still migrate it. Never carried alongside ROOT_KEY (it would ride every clone forever).
            CompoundTag legacy = event.getOriginal().getPersistentData().getCompound("luckytools_stats");
            if (!legacy.isEmpty()) {
                event.getEntity().getPersistentData().put("luckytools_stats", legacy.copy());
            }
        }
    }
}
