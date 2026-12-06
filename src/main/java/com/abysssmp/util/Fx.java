package com.abysssmp.util;

import com.abysssmp.AbyssSMP;
import com.abysssmp.weapon.Items;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

public final class Fx {

    private static final Set<UUID> STUNNED = new HashSet<>();

    private Fx() {}

    public static void actionBar(Player p, String mini) {
        p.sendActionBar(Items.text(mini));
    }

    /** The living entity the player is looking at, or null. */
    public static LivingEntity target(Player p, double range) {
        Location eye = p.getEyeLocation();
        RayTraceResult r = p.getWorld().rayTraceEntities(eye, eye.getDirection(), range, 0.6,
                e -> e instanceof LivingEntity && !e.equals(p) && !(e instanceof ArmorStand) && !e.isDead());
        if (r == null || !(r.getHitEntity() instanceof LivingEntity le)) return null;
        // don't hit things through walls
        RayTraceResult block = p.getWorld().rayTraceBlocks(eye, eye.getDirection(),
                eye.distance(le.getEyeLocation()), org.bukkit.FluidCollisionMode.NEVER, true);
        if (block != null && block.getHitBlock() != null) return null;
        return le;
    }

    public static Particle.DustOptions dust(int r, int g, int b, float size) {
        return new Particle.DustOptions(Color.fromRGB(r, g, b), size);
    }

    public static void line(Location from, Location to, Particle.DustOptions dust) {
        World w = from.getWorld();
        Vector diff = to.toVector().subtract(from.toVector());
        double len = diff.length();
        if (len < 0.01) return;
        Vector step = diff.normalize().multiply(0.3);
        Location cur = from.clone();
        for (double d = 0; d < len; d += 0.3) {
            w.spawnParticle(Particle.DUST, cur, 1, 0, 0, 0, 0, dust);
            cur.add(step);
        }
    }

    public static boolean isStunned(Entity e) {
        return STUNNED.contains(e.getUniqueId());
    }

    /** Chains an entity in place with a rotating square of chain particles. */
    public static void chain(LivingEntity target, int ticks) {
        hold(target, ticks, true);
    }

    /** Stuns an entity in place without the chain visuals. */
    public static void stun(LivingEntity target, int ticks) {
        hold(target, ticks, false);
    }

    private static void hold(LivingEntity target, int ticks, boolean chains) {
        if (STUNNED.contains(target.getUniqueId())) return;
        STUNNED.add(target.getUniqueId());
        Location anchor = target.getLocation().clone();
        if (chains) {
            target.getWorld().playSound(anchor, Sound.BLOCK_CHAIN_PLACE, 1.5f, 0.6f);
            target.getWorld().playSound(anchor, Sound.ENTITY_WARDEN_ATTACK_IMPACT, 1f, 0.8f);
        }
        target.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, 6, false, false));
        Particle.DustOptions chainDust = dust(60, 60, 70, 1.2f);

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t++ >= ticks || !target.isValid() || target.isDead()) {
                    STUNNED.remove(target.getUniqueId());
                    cancel();
                    return;
                }
                Location now = target.getLocation();
                if (now.getWorld() == anchor.getWorld() && now.distanceSquared(anchor) > 0.04) {
                    Location back = anchor.clone();
                    back.setYaw(now.getYaw());
                    back.setPitch(now.getPitch());
                    target.teleport(back);
                }
                target.setVelocity(new Vector(0, Math.min(0, target.getVelocity().getY()), 0));
                if (!chains) return;

                double angle = Math.toRadians(t * 6);
                double half = 0.9;
                for (double h : new double[]{0.4, 1.1, 1.8}) {
                    for (int side = 0; side < 4; side++) {
                        for (double s = -half; s <= half; s += 0.3) {
                            double x, z;
                            switch (side) {
                                case 0 -> { x = s; z = -half; }
                                case 1 -> { x = half; z = s; }
                                case 2 -> { x = -s; z = half; }
                                default -> { x = -half; z = -s; }
                            }
                            double rx = x * Math.cos(angle) - z * Math.sin(angle);
                            double rz = x * Math.sin(angle) + z * Math.cos(angle);
                            anchor.getWorld().spawnParticle(Particle.DUST,
                                    anchor.clone().add(rx, h, rz), 1, 0, 0, 0, 0, chainDust);
                        }
                    }
                }
            }
        }.runTaskTimer(AbyssSMP.get(), 0L, 1L);
    }

    public static void clearAll() {
        STUNNED.clear();
    }
}
