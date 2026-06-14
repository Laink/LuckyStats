package com.lwi.luckystats.util;

import java.lang.reflect.Method;

/**
 * Reflectively reads the current Majrusz's Progressive Difficulty global game stage.
 * Avoids a hard mod dependency: returns {@code "unknown"} if Majrusz isn't loaded.
 *
 * Mirrors the {@code GameStageHelper.getGlobalGameStage().getId()} call used in
 * {@code kubejs/server_scripts/auto_gamestage.js}.
 */
public final class MajruszStageProbe {
    private static final Method GET_GLOBAL;
    private static final Method GET_ID;

    static {
        Method getGlobal = null;
        Method getId = null;
        try {
            Class<?> helper = Class.forName("com.majruszsdifficulty.gamestage.GameStageHelper");
            getGlobal = helper.getMethod("getGlobalGameStage");
            getId = getGlobal.getReturnType().getMethod("getId");
        } catch (Throwable ignored) {
            // Majrusz absent or API moved -- stage will report "unknown".
        }
        GET_GLOBAL = getGlobal;
        GET_ID = getId;
    }

    private MajruszStageProbe() {}

    public static String getCurrentStage() {
        if (GET_GLOBAL == null || GET_ID == null) {
            return "unknown";
        }
        try {
            Object stage = GET_GLOBAL.invoke(null);
            return String.valueOf(GET_ID.invoke(stage));
        } catch (Throwable e) {
            return "unknown";
        }
    }
}
