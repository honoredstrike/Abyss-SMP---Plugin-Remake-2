package com.abysssmp.weapon;

import com.abysssmp.AbyssSMP;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.NamespacedKey;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.inventory.EquipmentSlotGroup;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.inventory.ItemFlag;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;

public final class Items {

    private static final MiniMessage MM = MiniMessage.miniMessage();
    private static NamespacedKey key;

    /** Built-in texture mapping, used when config.yml doesn't list a weapon. */
    private static final java.util.Map<Weapon, String> DEFAULT_MODELS = java.util.Map.of(
            Weapon.ENVY, "abyss:envy",
            Weapon.REDLINE, "abyss:redline",
            Weapon.REDLINE_ASCENDED, "abyss:redline_upgraded",
            Weapon.WINGS_OF_DAEDALUS, "abyss:wings_of_daedalus",
            Weapon.PUZZLE, "abyss:puzzle",
            Weapon.MAZEHEART, "abyss:mazeheart",
            Weapon.SCARLET_VOW, "abyss:scarlet_vow",
            Weapon.AURORA, "abyss:aurora",
            Weapon.BLAZING_SOUL, "abyss:blazing_soul");

    private Items() {}

    public static void init(AbyssSMP plugin) {
        key = new NamespacedKey(plugin, "weapon");
    }

    public static Component text(String mini) {
        return MM.deserialize(mini).decoration(TextDecoration.ITALIC, false);
    }

    public static ItemStack create(Weapon w) {
        AbyssSMP plugin = AbyssSMP.get();
        ItemStack item = new ItemStack(w.material());
        ItemMeta meta = item.getItemMeta();
        meta.displayName(text(w.displayName()));

        List<Component> lore = new ArrayList<>();
        for (String line : w.lore()) lore.add(text("<gray>" + line));
        if (w.superweapon()) {
            lore.add(Component.empty());
            lore.add(text("<dark_purple><italic>Superweapon"));
        }
        meta.lore(lore);

        if (w.unbreakable()) {
            meta.setUnbreakable(true);
            meta.addItemFlags(ItemFlag.HIDE_UNBREAKABLE);
        }
        meta.setEnchantmentGlintOverride(true);
        meta.getPersistentDataContainer().set(key, PersistentDataType.STRING, w.id());
        if (plugin.getConfig().getBoolean("custom-textures", true)) {
            String model = plugin.getConfig().getString("item-models." + w.id(), DEFAULT_MODELS.getOrDefault(w, ""));
            NamespacedKey key = model == null || model.isBlank() ? null : NamespacedKey.fromString(model);
            if (key != null) meta.setItemModel(key);
        }
        item.setItemMeta(meta);

        switch (w) {
            case REAPERS_SCYTHE, AURORA -> item.addUnsafeEnchantment(Enchantment.SHARPNESS, 6);
            case ENVY -> item.addUnsafeEnchantment(Enchantment.SHARPNESS, 8);
            case REDLINE -> item.addUnsafeEnchantment(Enchantment.SHARPNESS, 6);
            case REDLINE_ASCENDED -> {
                item.addUnsafeEnchantment(Enchantment.SHARPNESS, 8);
                item.addUnsafeEnchantment(Enchantment.FIRE_ASPECT, 3);
            }
            case SCARLET_VOW -> {
                item.addUnsafeEnchantment(Enchantment.PROTECTION, 5);
                applyScarletVow(item, 0);
            }
            case TEMPEST -> item.addUnsafeEnchantment(Enchantment.POWER,
                    plugin.getConfig().getInt("weapons.tempest.power-level", 10));
            case CHARGED_BLAZE_ROD, CHARGED_STRING -> {
                item.addUnsafeEnchantment(Enchantment.POWER, 10);
                item.addUnsafeEnchantment(Enchantment.UNBREAKING, 10);
            }
            default -> { }
        }
        return item;
    }

    /**
     * Scarlet Vow stats: 50 hearts, almost no knockback, more speed and damage.
     * Each player kill adds 1 more heart (up to +20 hearts).
     */
    public static void applyScarletVow(ItemStack item, int kills) {
        AbyssSMP plugin = AbyssSMP.get();
        var c = plugin.getConfig();
        ItemMeta meta = item.getItemMeta();
        NamespacedKey killsKey = new NamespacedKey(plugin, "scarlet_kills");
        meta.getPersistentDataContainer().set(killsKey, PersistentDataType.INTEGER, kills);
        int maxBonus = c.getInt("weapons.scarlet_vow.max-kill-hearts", 20);
        double hearts = c.getDouble("weapons.scarlet_vow.hearts", 50) + Math.min(kills, maxBonus);
        EquipmentSlotGroup head = EquipmentSlotGroup.HEAD;
        meta.removeAttributeModifier(Attribute.MAX_HEALTH);
        meta.removeAttributeModifier(Attribute.KNOCKBACK_RESISTANCE);
        meta.removeAttributeModifier(Attribute.MOVEMENT_SPEED);
        meta.removeAttributeModifier(Attribute.ATTACK_DAMAGE);
        meta.removeAttributeModifier(Attribute.ARMOR);
        meta.removeAttributeModifier(Attribute.ARMOR_TOUGHNESS);
        meta.addAttributeModifier(Attribute.MAX_HEALTH, new AttributeModifier(
                new NamespacedKey(plugin, "scarlet_health"), hearts * 2 - 20, AttributeModifier.Operation.ADD_NUMBER, head));
        meta.addAttributeModifier(Attribute.KNOCKBACK_RESISTANCE, new AttributeModifier(
                new NamespacedKey(plugin, "scarlet_knockback"), 0.9, AttributeModifier.Operation.ADD_NUMBER, head));
        meta.addAttributeModifier(Attribute.MOVEMENT_SPEED, new AttributeModifier(
                new NamespacedKey(plugin, "scarlet_speed"), c.getDouble("weapons.scarlet_vow.speed-bonus", 0.3),
                AttributeModifier.Operation.ADD_SCALAR, head));
        meta.addAttributeModifier(Attribute.ATTACK_DAMAGE, new AttributeModifier(
                new NamespacedKey(plugin, "scarlet_damage"), c.getDouble("weapons.scarlet_vow.damage-bonus", 0.3),
                AttributeModifier.Operation.ADD_SCALAR, head));
        // custom modifiers replace the helmet's normal armor, so add it back
        meta.addAttributeModifier(Attribute.ARMOR, new AttributeModifier(
                new NamespacedKey(plugin, "scarlet_armor"), 3, AttributeModifier.Operation.ADD_NUMBER, head));
        meta.addAttributeModifier(Attribute.ARMOR_TOUGHNESS, new AttributeModifier(
                new NamespacedKey(plugin, "scarlet_toughness"), 3, AttributeModifier.Operation.ADD_NUMBER, head));
        item.setItemMeta(meta);
    }

    public static int scarletKills(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return 0;
        Integer k = item.getItemMeta().getPersistentDataContainer()
                .get(new NamespacedKey(AbyssSMP.get(), "scarlet_kills"), PersistentDataType.INTEGER);
        return k == null ? 0 : k;
    }

    public static Weapon get(ItemStack item) {
        if (item == null || item.getType().isAir() || !item.hasItemMeta()) return null;
        String id = item.getItemMeta().getPersistentDataContainer().get(key, PersistentDataType.STRING);
        return Weapon.byId(id);
    }

    public static boolean is(ItemStack item, Weapon w) {
        return get(item) == w;
    }
}
