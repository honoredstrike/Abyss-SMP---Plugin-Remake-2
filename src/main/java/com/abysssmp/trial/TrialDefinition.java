package com.abysssmp.trial;

import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/** What a weapon's trial costs and what stages it has. */
public record TrialDefinition(Weapon weapon, int requiredPlayers, Map<Material, Integer> offering, List<TrialStage> stages) {

    public static TrialDefinition load(Weapon w, ConfigurationSection sec, Logger log) {
        if (sec == null) return null;
        Map<Material, Integer> offering = new LinkedHashMap<>();
        for (String s : sec.getStringList("offering")) {
            String[] parts = s.split(":");
            Material m = Material.matchMaterial(parts[0].trim());
            if (m == null) {
                log.warning("[AbyssSMP] Unknown offering material '" + parts[0] + "' in trial " + w.id());
                continue;
            }
            int amount = 1;
            if (parts.length > 1) {
                try { amount = Integer.parseInt(parts[1].trim()); } catch (NumberFormatException ignored) { }
            }
            offering.merge(m, amount, Integer::sum);
        }
        List<TrialStage> stages = TrialStage.parseAll(sec.getMapList("stages"), log, w.id());
        if (stages.isEmpty()) {
            log.warning("[AbyssSMP] Trial " + w.id() + " has no valid stages, skipping it.");
            return null;
        }
        return new TrialDefinition(w, Math.max(1, sec.getInt("required-players", 1)), offering, stages);
    }

    /** Counts plain (non-custom) items of a material. */
    public static int count(PlayerInventory inv, Material m) {
        int n = 0;
        for (ItemStack i : inv.getStorageContents()) {
            if (i != null && i.getType() == m && Items.get(i) == null) n += i.getAmount();
        }
        return n;
    }

    public boolean hasOffering(Player p) {
        for (Map.Entry<Material, Integer> e : offering.entrySet()) {
            if (count(p.getInventory(), e.getKey()) < e.getValue()) return false;
        }
        return true;
    }

    /** Removes the given amount of plain items. */
    public static void take(PlayerInventory inv, Material m, int amount) {
        ItemStack[] contents = inv.getStorageContents();
        for (int s = 0; s < contents.length && amount > 0; s++) {
            ItemStack i = contents[s];
            if (i == null || i.getType() != m || Items.get(i) != null) continue;
            int use = Math.min(amount, i.getAmount());
            i.setAmount(i.getAmount() - use);
            amount -= use;
            contents[s] = i.getAmount() <= 0 ? null : i;
        }
        inv.setStorageContents(contents);
    }

    public void takeOffering(Player p) {
        for (Map.Entry<Material, Integer> e : offering.entrySet()) take(p.getInventory(), e.getKey(), e.getValue());
    }

    public void refund(Player p) {
        for (Map.Entry<Material, Integer> e : offering.entrySet()) {
            int left = e.getValue();
            while (left > 0) {
                int stack = Math.min(left, e.getKey().getMaxStackSize());
                p.getInventory().addItem(new ItemStack(e.getKey(), stack))
                        .values().forEach(extra -> p.getWorld().dropItemNaturally(p.getLocation(), extra));
                left -= stack;
            }
        }
    }
}
