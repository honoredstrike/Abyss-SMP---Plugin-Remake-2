package com.abysssmp;

import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Registry;
import org.bukkit.Sound;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Quakitus's Enchantment Table: enchant anything with anything. */
public final class QEnchantCommand implements TabExecutor {

    private final AbyssSMP plugin;

    public QEnchantCommand(AbyssSMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); return true; }
        if (!p.hasPermission("abysssmp.qenchant")) { p.sendMessage(Items.text("<red>No permission.")); return true; }
        if (!Items.is(p.getInventory().getItemInOffHand(), Weapon.QUAKITUS_TABLE)) {
            p.sendMessage(Items.text("<red>Hold Quakitus's Enchantment Table in your offhand."));
            return true;
        }
        if (args.length < 2) { p.sendMessage(Items.text("<red>/qenchant <enchantment> <level>")); return true; }

        Enchantment ench = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(args[0].toLowerCase(Locale.ROOT)));
        if (ench == null) { p.sendMessage(Items.text("<red>Unknown enchantment.")); return true; }
        int level;
        try { level = Integer.parseInt(args[1]); } catch (NumberFormatException ex) {
            p.sendMessage(Items.text("<red>Level must be a number."));
            return true;
        }
        int max = plugin.getConfig().getInt("weapons.quakitus_table.max-level", 10);
        if (level < 1 || level > max) { p.sendMessage(Items.text("<red>Level must be 1-" + max + ".")); return true; }

        ItemStack hand = p.getInventory().getItemInMainHand();
        if (hand.getType().isAir()) { p.sendMessage(Items.text("<red>Hold the item you want to enchant.")); return true; }
        if (Items.get(hand) != null && Items.get(hand).superweapon()) {
            p.sendMessage(Items.text("<red>The table refuses to touch another superweapon."));
            return true;
        }
        if (!plugin.abilities().cooldowns().check(p, "qtable", "The table")) return true;
        plugin.abilities().cooldowns().set(p, "qtable", plugin.getConfig().getDouble("weapons.quakitus_table.cooldown", 10));

        hand.addUnsafeEnchantment(ench, level);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1.5f, 0.8f);
        p.getWorld().spawnParticle(Particle.ENCHANT, p.getLocation().add(0, 1.5, 0), 120, 0.6, 0.8, 0.6, 1);
        p.sendMessage(Items.text("<blue>The table glows. <white>" + ench.getKey().getKey() + " " + level + "<blue> applied."));
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        if (args.length == 1) {
            for (Enchantment e : Registry.ENCHANTMENT) out.add(e.getKey().getKey());
            String last = args[0].toLowerCase(Locale.ROOT);
            out.removeIf(s -> !s.startsWith(last));
        } else if (args.length == 2) {
            for (int i = 1; i <= plugin.getConfig().getInt("weapons.quakitus_table.max-level", 10); i++) out.add(String.valueOf(i));
        }
        return out;
    }
}
