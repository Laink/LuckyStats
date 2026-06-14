package com.lwi.luckystats.mixin;

import com.lwi.luckystats.util.PlayerStatsAccess;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.lang.reflect.Field;

/**
 * Hook PureSuffering's invasion start. {@code InvasionManager.setInvasions(ServerLevel)}
 * is the one place where the server picks the next session's invasions and broadcasts
 * {@code InvasionStartPacket} to clients (line 127 in v1.6.0.5R). At RETURN we inspect
 * the private {@code sessions[activeSession]} field via reflection: if it's non-null a
 * real invasion has started (cancels leave it null), and every player in the affected
 * level gets a +1 to their lifetime invasion counter.
 */
@Mixin(targets = "dev.theagameplayer.puresuffering.world.level.InvasionManager", remap = false)
public class InvasionManagerMixin {
    private static final Logger LOGGER = LoggerFactory.getLogger("luckystats");

    @Inject(
            method = "setInvasions(Lnet/minecraft/server/level/ServerLevel;)V",
            at = @At("RETURN"),
            remap = false,
            require = 0
    )
    private void luckytools_countInvasion(ServerLevel levelIn, CallbackInfo ci) {
        try {
            Field sessionsField = this.getClass().getDeclaredField("sessions");
            sessionsField.setAccessible(true);
            Object[] sessions = (Object[]) sessionsField.get(this);
            Field activeField = this.getClass().getDeclaredField("activeSession");
            activeField.setAccessible(true);
            int active = activeField.getInt(this);
            if (sessions == null || active < 0 || active >= sessions.length || sessions[active] == null) {
                return; // canceled or empty session -- don't count
            }
            int n = 0;
            for (ServerPlayer p : levelIn.players()) {
                PlayerStatsAccess.addInvasion(p);
                n++;
            }
            LOGGER.info("[invasion] started in {} -- counted for {} player(s)",
                    levelIn.dimension().location(), n);
        } catch (Throwable t) {
            LOGGER.warn("[invasion] reflection failed: {}", t.toString());
        }
    }
}
