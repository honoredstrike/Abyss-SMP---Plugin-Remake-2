package com.abysssmp.trial;

import com.abysssmp.AbyssSMP;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Watches dropped items for the two rituals:
 *  - Reaper's Scythe + 8 Player Souls on the ground (player close by) -> Envy
 *  - Charged Blaze Rod + Charged String on an Abyssal Altar -> Tempest
 */
public final class RitualTask implements Runnable {

    private final AbyssSMP plugin;

    public RitualTask(AbyssSMP plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        for (World world : Bukkit.getWorlds()) {
            for (Item item : world.getEntitiesByClass(Item.class)) {
                if (!item.isValid()) continue;
                Weapon w = Items.get(item.getItemStack());
                if (w == Weapon.REAPERS_SCYTHE) checkEnvy(item);
                else if (w == Weapon.CHARGED_BLAZE_ROD) checkTempest(item);
            }
        }
    }

    private void checkEnvy(Item scythe) {
        int needed = plugin.getConfig().getInt("weapons.envy.souls-needed", 8);
        List<Item> souls = new ArrayList<>();
        int total = 0;
        for (Entity e : scythe.getNearbyEntities(1.2, 1.2, 1.2)) {
            if (e instanceof Item i && Items.is(i.getItemStack(), Weapon.PLAYER_SOUL)) {
                souls.add(i);
                total += i.getItemStack().getAmount();
            }
        }
        if (total < needed) {
            if (total > 0) scythe.getWorld().spawnParticle(Particle.SCULK_SOUL, scythe.getLocation(), 2, 0.2, 0.2, 0.2, 0.01);
            return;
        }
        Player near = nearestPlayer(scythe.getLocation(), 5);
        if (near == null) return;
        if (plugin.altars().isClaimed(Weapon.ENVY)) {
            near.sendActionBar(Items.text("<red>Envy already exists on this server."));
            return;
        }

        // consume souls
        int left = needed;
        for (Item i : souls) {
            if (left <= 0) break;
            ItemStack st = i.getItemStack();
            int use = Math.min(left, st.getAmount());
            left -= use;
            if (use >= st.getAmount()) i.remove();
            else { st.setAmount(st.getAmount() - use); i.setItemStack(st); }
        }
        Location at = scythe.getLocation();
        scythe.remove();
        plugin.altars().release(Weapon.REAPERS_SCYTHE); // the scythe is gone, it can be earned again
        plugin.altars().claim(Weapon.ENVY, near.getName());

        World w = at.getWorld();
        w.playSound(at, Sound.ENTITY_WARDEN_SONIC_CHARGE, 2f, 0.6f);
        w.spawnParticle(Particle.SOUL, at, 80, 0.6, 1, 0.6, 0.05);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            w.strikeLightningEffect(at);
            w.spawnParticle(Particle.SCULK_SOUL, at, 150, 0.5, 1.5, 0.5, 0.1);
            w.playSound(at, Sound.ENTITY_WITHER_SPAWN, 1.5f, 0.6f);
            Item envy = w.dropItem(at.clone().add(0, 0.5, 0), Items.create(Weapon.ENVY));
            envy.setVelocity(new org.bukkit.util.Vector(0, 0.2, 0));
            Bukkit.broadcast(Items.text("<dark_purple>[Abyss] <white>" + near.getName()
                    + " ascended the Reaper's Scythe into <dark_red><bold>Envy</bold><white>!"));
        }, 40L);
    }

    private void checkTempest(Item rod) {
        Block below = rod.getLocation().subtract(0, 0.3, 0).getBlock();
        if (!plugin.altars().isAltar(below)) return;
        Item string = null;
        for (Entity e : rod.getNearbyEntities(1.5, 1.5, 1.5)) {
            if (e instanceof Item i && Items.is(i.getItemStack(), Weapon.CHARGED_STRING)) { string = i; break; }
        }
        if (string == null) {
            rod.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, rod.getLocation(), 3, 0.2, 0.2, 0.2, 0);
            return;
        }
        if (plugin.trials().sessionAt(below) != null) return;

        Location at = below.getLocation().add(0.5, 1.2, 0.5);
        Player near = nearestPlayer(at, 8);
        rod.remove();
        string.remove();
        World w = at.getWorld();
        w.playSound(at, Sound.ITEM_TRIDENT_THUNDER, 2f, 0.8f);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            w.strikeLightningEffect(at);
            w.spawnParticle(Particle.ELECTRIC_SPARK, at, 150, 0.5, 1, 0.5, 0.2);
            w.dropItem(at, Items.create(Weapon.TEMPEST));
            Bukkit.broadcast(Items.text("<dark_purple>[Abyss] <yellow><bold>Tempest</bold><white> has been forged"
                    + (near != null ? " by " + near.getName() : "") + "!"));
        }, 30L);
    }

    private static Player nearestPlayer(Location l, double r) {
        Player best = null;
        double bd = r * r;
        for (Player p : l.getWorld().getPlayers()) {
            double d = p.getLocation().distanceSquared(l);
            if (d <= bd) { bd = d; best = p; }
        }
        return best;
    }
}
