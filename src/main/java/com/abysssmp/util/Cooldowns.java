package com.abysssmp.util;

import org.bukkit.entity.Player;

import java.util.HashMap;
import java.util.Map;

public final class Cooldowns {

    private final Map<String, Long> until = new HashMap<>();

    private static String k(Player p, String key) {
        return p.getUniqueId() + ":" + key;
    }

    /** True if ready. If not ready, tells the player how long is left. */
    public boolean check(Player p, String key, String niceName) {
        Long end = until.get(k(p, key));
        long now = System.currentTimeMillis();
        if (end == null || now >= end) return true;
        double left = (end - now) / 1000.0;
        Fx.actionBar(p, "<red>" + niceName + " is on cooldown: <white>" + String.format("%.1f", left) + "s");
        return false;
    }

    public void set(Player p, String key, double seconds) {
        until.put(k(p, key), System.currentTimeMillis() + (long) (seconds * 1000));
    }
}
