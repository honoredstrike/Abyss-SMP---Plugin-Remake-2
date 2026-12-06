package com.abysssmp.trial;

import org.bukkit.Material;
import org.bukkit.entity.EntityType;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One stage of a trial, read from config.yml. */
public record TrialStage(
        Type type,
        String name,
        EntityType mob,
        int waves,
        int perWave,
        double healthMultiplier,
        double health,
        double damage,
        String special,
        Material material,
        int amount,
        int size,
        int timeSeconds
) {

    public enum Type { WAVES, BOSS, COLLECT, MAZE }

    public static List<TrialStage> parseAll(List<Map<?, ?>> raw, java.util.logging.Logger log, String trialId) {
        List<TrialStage> out = new ArrayList<>();
        for (Map<?, ?> m : raw) {
            try {
                out.add(parse(m));
            } catch (Exception ex) {
                log.warning("[AbyssSMP] Bad stage in trial '" + trialId + "': " + m + " (" + ex.getMessage() + ")");
            }
        }
        return out;
    }

    private static TrialStage parse(Map<?, ?> m) {
        Type type = Type.valueOf(str(m, "type", "WAVES").toUpperCase(Locale.ROOT));
        EntityType mob = null;
        String mobName = str(m, "mob", null);
        if (mobName != null) mob = EntityType.valueOf(mobName.toUpperCase(Locale.ROOT));
        Material mat = null;
        String matName = str(m, "material", null);
        if (matName != null) {
            mat = Material.matchMaterial(matName);
            if (mat == null) throw new IllegalArgumentException("unknown material " + matName);
        }
        if ((type == Type.WAVES || type == Type.BOSS) && mob == null) throw new IllegalArgumentException("needs a mob");
        if (type == Type.COLLECT && mat == null) throw new IllegalArgumentException("needs a material");
        return new TrialStage(
                type,
                str(m, "name", type.name()),
                mob,
                num(m, "waves", 3).intValue(),
                num(m, "per-wave", 4).intValue(),
                num(m, "health-multiplier", 1).doubleValue(),
                num(m, "health", 200).doubleValue(),
                num(m, "damage", 10).doubleValue(),
                str(m, "special", "none").toLowerCase(Locale.ROOT),
                mat,
                num(m, "amount", 32).intValue(),
                Math.max(4, Math.min(20, num(m, "size", 10).intValue())),
                num(m, "time", 300).intValue()
        );
    }

    private static String str(Map<?, ?> m, String key, String def) {
        Object o = m.get(key);
        return o == null ? def : o.toString();
    }

    private static Number num(Map<?, ?> m, String key, Number def) {
        Object o = m.get(key);
        if (o instanceof Number n) return n;
        if (o != null) {
            try { return Double.parseDouble(o.toString()); } catch (NumberFormatException ignored) { }
        }
        return def;
    }

    /** Short description for the altar menu. */
    public String describe() {
        return switch (type) {
            case WAVES -> "Survive " + waves + " waves of " + perWave + " " + pretty(mob.name());
            case BOSS -> "Defeat the boss (" + pretty(mob.name()) + ", " + (int) health + " HP)";
            case COLLECT -> "Bring " + amount + " " + pretty(material.name()) + " to the altar";
            case MAZE -> "Escape a " + size + "x" + size + " labyrinth";
        };
    }

    public static String pretty(String enumName) {
        String[] parts = enumName.toLowerCase(Locale.ROOT).split("_");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(p.charAt(0))).append(p.substring(1));
        }
        return sb.toString();
    }
}
