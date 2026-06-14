package com.lwi.luckystats.util;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.registries.ForgeRegistries;

/** Detects lucky blocks: the "lucky" namespace (base mod + addons), plus cross-mod naming conventions. */
public final class LuckyBlocks {
    public static final String LUCKY_NAMESPACE = "lucky";

    private LuckyBlocks() {}

    public static boolean isLuckyBlock(BlockState state) {
        return isLuckyBlock(state.getBlock());
    }

    public static boolean isLuckyBlock(Block block) {
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        if (id == null) {
            return false;
        }
        if (LUCKY_NAMESPACE.equals(id.getNamespace())) {
            return true;
        }
        // Lucky blocks living in other mods' namespaces (e.g. fuze_relics:lucky_blockling).
        String path = id.getPath();
        return path.contains("lucky_block") || path.contains("luckyblock");
    }
}
