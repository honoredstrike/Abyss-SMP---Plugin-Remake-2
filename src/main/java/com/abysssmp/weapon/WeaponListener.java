package com.abysssmp.weapon;

import com.abysssmp.AbyssSMP;
import com.abysssmp.util.Fx;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.AbstractArrow;
import org.bukkit.entity.Item;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityShootBowEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.entity.ItemDespawnEvent;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.UUID;

public final class WeaponListener implements Listener {

    private final AbyssSMP plugin;
    private final Abilities ab;

    public WeaponListener(AbyssSMP plugin, Abilities ab) {
        this.plugin = plugin;
        this.ab = ab;
    }

    // ─────────────── right-click abilities ───────────────

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        // altar clicks are handled by the altar listener
        if (e.getClickedBlock() != null && plugin.altars().isAltar(e.getClickedBlock())) return;
        Player p = e.getPlayer();
        Weapon w = Items.get(p.getInventory().getItemInMainHand());
        if (w == null) return;
        if (ab.use(p, w)) {
            e.setUseItemInHand(Event.Result.DENY);
            e.setUseInteractedBlock(Event.Result.DENY);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInteractEntity(PlayerInteractEntityEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        Player p = e.getPlayer();
        Weapon w = Items.get(p.getInventory().getItemInMainHand());
        if (w == null) return;
        if (ab.use(p, w)) e.setCancelled(true);
    }

    @EventHandler
    public void onSneak(PlayerToggleSneakEvent e) {
        if (!e.isSneaking()) return;
        Player p = e.getPlayer();
        if (Abilities.hasWings(p)) ab.onWingsSneak(p);
    }

    // ─────────────── combat ───────────────

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof LivingEntity target)) return;
        if (!(e.getDamager() instanceof Player p)) return;
        Weapon w = Items.get(p.getInventory().getItemInMainHand());
        if (w == Weapon.MAZEHEART) {
            ab.onMazeheartHit(p, target, p.getFallDistance() > 1.5f);
        } else if (e.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK
                && (w == Weapon.REAPERS_SCYTHE || w == Weapon.ENVY)) {
            ab.onScytheHit(p, target, w);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTempestArrowHit(EntityDamageByEntityEvent e) {
        if (!(e.getDamager() instanceof AbstractArrow arrow)) return;
        if (!arrow.getPersistentDataContainer().has(ab.tempestArrowKey, PersistentDataType.BYTE)) return;
        double min = plugin.getConfig().getDouble("weapons.tempest.min-arrow-damage", 20);
        if (e.getDamage() < min) e.setDamage(min);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent e) {
        if (e.getEntity() instanceof LivingEntity le) ab.onLinkedDamage(le, e.getFinalDamage());
    }

    @EventHandler(ignoreCancelled = true)
    public void onWingsDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player p)) return;
        if (e.getCause() != EntityDamageEvent.DamageCause.FALL && e.getCause() != EntityDamageEvent.DamageCause.FLY_INTO_WALL) return;
        if (Items.is(p.getInventory().getChestplate(), Weapon.WINGS_OF_DAEDALUS)) e.setCancelled(true);
    }

    @EventHandler
    public void onPlayerDeath(PlayerDeathEvent e) {
        ab.endCrumble(e.getEntity());
        for (org.bukkit.inventory.ItemStack drop : e.getDrops()) ab.restoreCrumbled(drop);
        Player killer = e.getEntity().getKiller();
        if (killer == null) return;
        handleKill(killer, true);
        Weapon w = Items.get(killer.getInventory().getItemInMainHand());
        if ((w == Weapon.REAPERS_SCYTHE || w == Weapon.ENVY)
                && plugin.getConfig().getBoolean("reaper-kills-drop-souls", true)) {
            e.getDrops().add(Items.create(Weapon.PLAYER_SOUL));
        }
    }

    @EventHandler
    public void onMobDeath(EntityDeathEvent e) {
        if (e.getEntity() instanceof Player) return;
        if (ab.cloneOwner(e.getEntity()) != null) {
            e.getDrops().clear();
            e.setDroppedExp(0);
            return;
        }
        Player killer = e.getEntity().getKiller();
        if (killer != null) handleKill(killer, false);
    }

    private void handleKill(Player killer, boolean victimWasPlayer) {
        if (Items.is(killer.getInventory().getItemInMainHand(), Weapon.ENVY)) ab.onEnvyKill(killer);
        if (Items.is(killer.getInventory().getHelmet(), Weapon.SCARLET_VOW)) ab.onScarletKill(killer, victimWasPlayer);
    }

    // ─────────────── Mazeheart crumble safety ───────────────

    @EventHandler
    public void onQuit(org.bukkit.event.player.PlayerQuitEvent e) {
        ab.endCrumble(e.getPlayer());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDrop(org.bukkit.event.player.PlayerDropItemEvent e) {
        org.bukkit.inventory.ItemStack st = e.getItemDrop().getItemStack();
        ab.restoreCrumbled(st);
        e.getItemDrop().setItemStack(st);
    }

    // ─────────────── Tempest ───────────────

    @EventHandler(ignoreCancelled = true)
    public void onShoot(EntityShootBowEvent e) {
        if (!Items.is(e.getBow(), Weapon.TEMPEST)) return;
        if (!(e.getProjectile() instanceof AbstractArrow arrow)) return;
        arrow.getPersistentDataContainer().set(ab.tempestArrowKey, PersistentDataType.BYTE, (byte) 1);
        arrow.setCritical(true);
        arrow.getWorld().playSound(arrow.getLocation(), Sound.ITEM_TRIDENT_THUNDER, 0.6f, 1.6f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t++ > 100 || !arrow.isValid() || arrow.isInBlock()) { cancel(); return; }
                arrow.getWorld().spawnParticle(Particle.ELECTRIC_SPARK, arrow.getLocation(), 3, 0.05, 0.05, 0.05, 0);
                arrow.getWorld().spawnParticle(Particle.DUST, arrow.getLocation(), 1, 0, 0, 0, 0, Fx.dust(255, 230, 60, 1f));
            }
        }.runTaskTimer(plugin, 1, 1);
    }

    @EventHandler
    public void onProjectileHit(ProjectileHitEvent e) {
        Projectile proj = e.getEntity();
        if (proj.getPersistentDataContainer().has(ab.puzzleKey, PersistentDataType.STRING)) {
            ab.onPuzzleHit(proj, e.getHitEntity());
            return;
        }
        if (!proj.getPersistentDataContainer().has(ab.tempestArrowKey, PersistentDataType.BYTE)) return;
        Location at = e.getHitEntity() != null ? e.getHitEntity().getLocation() : proj.getLocation();
        at.getWorld().strikeLightningEffect(at);
    }

    // ─────────────── Aurora clones ───────────────

    @EventHandler(ignoreCancelled = true)
    public void onCloneTarget(EntityTargetLivingEntityEvent e) {
        UUID owner = ab.cloneOwner(e.getEntity());
        if (owner != null && e.getTarget() != null) {
            UUID targetOwner = ab.cloneOwner(e.getTarget());
            if (e.getTarget().getUniqueId().equals(owner) || owner.equals(targetOwner)) e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onCloneHitsOwner(EntityDamageByEntityEvent e) {
        UUID owner = ab.cloneOwner(e.getDamager());
        if (owner != null && e.getEntity().getUniqueId().equals(owner)) e.setCancelled(true);
    }

    // ─────────────── blocks ───────────────

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        Weapon w = Items.get(e.getItemInHand());
        if (w == Weapon.QUAKITUS_TABLE) {
            e.setCancelled(true);
            Fx.actionBar(e.getPlayer(), "<blue>Hold the table in your offhand and use /qenchant.");
        }
    }

    // ─────────────── protect dropped weapons ───────────────

    @EventHandler
    public void onItemSpawn(ItemSpawnEvent e) {
        if (!plugin.getConfig().getBoolean("protect-dropped-weapons", true)) return;
        Item item = e.getEntity();
        Weapon w = Items.get(item.getItemStack());
        if (w == Weapon.MAZEHEART) {
            org.bukkit.inventory.ItemStack st = item.getItemStack();
            ab.restoreCrumbled(st);
            item.setItemStack(st);
        }
        if (w == null || !(w.superweapon() || w == Weapon.CHARGED_BLAZE_ROD || w == Weapon.CHARGED_STRING
                || w == Weapon.BLAZING_SOUL)) return;
        item.setInvulnerable(true);
        item.setUnlimitedLifetime(true);
        item.setGlowing(true);
    }

    @EventHandler
    public void onDespawn(ItemDespawnEvent e) {
        Weapon w = Items.get(e.getEntity().getItemStack());
        if (w != null && w.superweapon() && plugin.getConfig().getBoolean("protect-dropped-weapons", true)) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onItemDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Item item)) return;
        Weapon w = Items.get(item.getItemStack());
        if (w != null && w.superweapon() && plugin.getConfig().getBoolean("protect-dropped-weapons", true)) {
            e.setCancelled(true);
        }
    }
}
