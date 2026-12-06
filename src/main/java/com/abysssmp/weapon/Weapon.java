package com.abysssmp.weapon;

import org.bukkit.Material;

import java.util.List;

/**
 * Every custom item the plugin makes. "superweapon" = counts as one of the
 * unique weapons and shows up in the altar menu.
 */
public enum Weapon {

    REAPERS_SCYTHE("reapers_scythe", "NETHERITE_SWORD", "<dark_purple><bold>Reaper's Scythe", true, true, List.of(
            "Every <white>15 hits</white> in a row chains your target in place.",
            "<yellow>Sneak + Right-click</yellow> a target: Soul Link them",
            "with the nearest other player (they share damage).",
            "<dark_gray>Upgrade: drop it with 8 Player Souls on the ground.")),

    ENVY("envy", "NETHERITE_HOE", "<dark_red><bold>Envy", true, true, List.of(
            "The ascended Reaper's Scythe.",
            "Every <white>15 hits</white> in a row chains your target for 5s.",
            "<yellow>Sneak + Right-click</yellow>: Soul Link.",
            "Every <white>5 kills</white> earns an Uppercut charge.",
            "<yellow>Right-click</yellow> a target: Uppercut + slam + chain.")),

    REDLINE("redline", "NETHERITE_SPEAR,TRIDENT", "<red><bold>Redline", true, true, List.of(
            "A spear that fires a fiery laser beam.",
            "<yellow>Hold Right-click</yellow>: charge for 3s, then fire a beam",
            "that goes through blocks and can one-shot a player.",
            "Cooldown grows the more you use it in a short time.")),

    REDLINE_ASCENDED("redline_ascended", "NETHERITE_SPEAR,TRIDENT", "<gradient:#ff2200:#ffb300><bold>Redline: Ascended", true, true, List.of(
            "Redline, reforged with four Blazing Souls.",
            "<yellow>Hold Right-click</yellow>: charge for 1.5s and fire a",
            "wider, longer beam through blocks that ends in an explosion.",
            "Everything it touches burns. Cools down faster.")),

    WINGS_OF_DAEDALUS("wings_of_daedalus", "ELYTRA", "<white><bold>Wings of Daedalus", true, true, List.of(
            "Wings more real than any elytra.",
            "In your hotbar or worn: permanent <white>Speed III</white>.",
            "<yellow>Sneak in the air</yellow>: dash very quickly.",
            "<yellow>Sneak on the ground</yellow>: launch into the sky.",
            "No fall or wall damage while worn.")),

    PUZZLE("puzzle", "PRISMARINE_CRYSTALS", "<aqua><bold>Puzzle", true, false, List.of(
            "A cube that looks like a Rubik's cube.",
            "<yellow>Right-click</yellow> to throw it. Any player it hits",
            "has their whole inventory rearranged.",
            "About a minute cooldown. It comes back to you.")),

    MAZEHEART("mazeheart", "MACE", "<dark_green><bold>Mazeheart", true, true, List.of(
            "A mace from the heart of the labyrinth.",
            "Enchant and disenchant it like a normal mace.",
            "<white>3 mace hits in a row</white> unlock <dark_red><bold>CRUMBLE</bold></dark_red>:",
            " • nearby low-health players glow dark red",
            " • its enchantment levels are doubled",
            "Slams stun and send out a ripple of white rings.")),

    SCARLET_VOW("scarlet_vow", "NETHERITE_HELMET", "<dark_red><bold>Scarlet Vow", true, true, List.of(
            "A black and red crown that makes its wearer a god.",
            "<red>50 hearts</red>, almost no knockback,",
            "extra speed and extra damage.",
            "Every player killed while wearing it feeds the crown.")),

    AURORA("aurora", "NETHERITE_SWORD", "<light_purple><bold>Aurora", true, true, List.of(
            "Hazeli's blade. Its light bends around you.",
            "<yellow>Right-click</yellow>: blink a short distance.",
            "<yellow>Sneak + Right-click</yellow>: summon clones of yourself.")),

    TEMPEST("tempest", "BOW", "<yellow><bold>Tempest", true, true, List.of(
            "An unbreakable bow with <white>Power X</white>.",
            "Even an uncharged shot can drop a player in diamond.",
            "Arrows call down thunder where they land.")),

    QUAKITUS_TABLE("quakitus_table", "ENCHANTING_TABLE", "<blue><bold>Quakitus's Enchantment Table", true, false, List.of(
            "A glowing table that can enchant anything with anything.",
            "Hold it in your <white>offhand</white> and use",
            "<yellow>/qenchant <enchantment> <level></yellow>.")),

    // ── non-superweapon items ──
    PLAYER_SOUL("player_soul", "ECHO_SHARD", "<gray><bold>Player Soul", false, false, List.of(
            "A trapped soul. Eight of these can",
            "ascend the Reaper's Scythe into Envy.")),

    BLAZING_SOUL("blazing_soul", "BLAZE_POWDER", "<gold><bold>Blazing Soul", false, false, List.of(
            "Given by a sacred fire for burnt offerings.",
            "Four of these can ascend Redline.")),

    CHARGED_BLAZE_ROD("charged_blaze_rod", "BLAZE_ROD", "<gold>Charged Blaze Rod", false, false, List.of(
            "Half of the Tempest. Drop it on an Abyssal",
            "Altar together with the Charged String.")),

    CHARGED_STRING("charged_string", "STRING", "<gold>Charged String", false, false, List.of(
            "Half of the Tempest. Drop it on an Abyssal",
            "Altar together with the Charged Blaze Rod.")),

    ALTAR("abyssal_altar", "LODESTONE", "<dark_aqua><bold>Abyssal Altar", false, false, List.of(
            "Place it, then right-click it to see",
            "every superweapon and start its trials."));

    private final String id;
    private final String materials;
    private final String displayName;
    private final boolean superweapon;
    private final boolean unbreakable;
    private final List<String> lore;

    Weapon(String id, String materials, String displayName, boolean superweapon, boolean unbreakable, List<String> lore) {
        this.id = id;
        this.materials = materials;
        this.displayName = displayName;
        this.superweapon = superweapon;
        this.unbreakable = unbreakable;
        this.lore = lore;
    }

    public String id() { return id; }
    public String displayName() { return displayName; }
    public boolean superweapon() { return superweapon; }
    public boolean unbreakable() { return unbreakable; }
    public List<String> lore() { return lore; }

    /** First material in the list that exists on this server version. */
    public Material material() {
        for (String name : materials.split(",")) {
            Material m = Material.matchMaterial(name.trim());
            if (m != null && m.isItem()) return m;
        }
        return Material.NETHERITE_SWORD;
    }

    public static Weapon byId(String id) {
        if (id == null) return null;
        for (Weapon w : values()) if (w.id.equalsIgnoreCase(id)) return w;
        return null;
    }
}
