package com.abysssmp.weapon;

import com.abysssmp.AbyssSMP;
import com.abysssmp.util.Cooldowns;
import com.abysssmp.util.Fx;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.entity.Snowball;
import org.bukkit.entity.Zombie;
import org.bukkit.inventory.EntityEquipment;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.SkullMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/** All the active abilities and the state they need. */
public final class Abilities {

    private final AbyssSMP plugin;
    private final Cooldowns cd = new Cooldowns();
    private final Random random = new Random();

    // Reaper / Envy hit streaks: attacker -> (target, count)
    private final Map<UUID, UUID> streakTarget = new HashMap<>();
    private final Map<UUID, Integer> streakCount = new HashMap<>();
    // Envy kills and uppercut charges
    private final Map<UUID, Integer> envyKills = new HashMap<>();
    private final Map<UUID, Integer> uppercutCharges = new HashMap<>();
    // Soul links: entity -> partner, and when it ends
    private final Map<UUID, UUID> links = new HashMap<>();
    private final Map<UUID, Long> linkEnds = new HashMap<>();
    private boolean sharingDamage = false;
    // Mazeheart blocks that must not be broken, and what was there before
    // debounce: player -> server tick of last ability
    private final Map<UUID, Integer> lastUseTick = new HashMap<>();

    public final NamespacedKey cloneOwnerKey;
    public final NamespacedKey tempestArrowKey;
    public final NamespacedKey puzzleKey;
    public final NamespacedKey crumbleKey;

    public Abilities(AbyssSMP plugin) {
        this.plugin = plugin;
        this.cloneOwnerKey = new NamespacedKey(plugin, "clone_owner");
        this.tempestArrowKey = new NamespacedKey(plugin, "tempest_arrow");
        this.puzzleKey = new NamespacedKey(plugin, "puzzle_throw");
        this.crumbleKey = new NamespacedKey(plugin, "crumble_original");
    }

    private FileConfiguration cfg() { return plugin.getConfig(); }

    private double c(String path, double def) { return cfg().getDouble("weapons." + path, def); }

    // ─────────────────────── right-click routing ───────────────────────

    /** @return true if an ability was used (the vanilla use should be cancelled) */
    public boolean use(Player p, Weapon w) {
        int tick = Bukkit.getCurrentTick();
        Integer last = lastUseTick.get(p.getUniqueId());
        if (last != null && last == tick) return w != Weapon.REDLINE && w != Weapon.REDLINE_ASCENDED; // same click fired twice
        lastUseTick.put(p.getUniqueId(), tick);

        boolean sneak = p.isSneaking();
        return switch (w) {
            case REAPERS_SCYTHE -> sneak && soulLink(p, "reapers_scythe");
            case ENVY -> sneak ? soulLink(p, "envy") : uppercut(p);
            // Redline: hold right-click. Don't cancel the vanilla use, so the hand stays raised.
            case REDLINE, REDLINE_ASCENDED -> {
                redlineHeld.put(p.getUniqueId(), System.currentTimeMillis());
                redlineCharge(p, w);
                yield false;
            }
            case PUZZLE -> puzzleThrow(p);
            case AURORA -> sneak ? auroraClones(p) : auroraBlink(p);
            default -> false;
        };
    }

    // ─────────────────────── Reaper's Scythe / Envy ───────────────────────

    public void onScytheHit(Player p, LivingEntity target, Weapon w) {
        UUID id = p.getUniqueId();
        int count = target.getUniqueId().equals(streakTarget.get(id)) ? streakCount.getOrDefault(id, 0) + 1 : 1;
        streakTarget.put(id, target.getUniqueId());
        streakCount.put(id, count);

        String path = w == Weapon.ENVY ? "envy" : "reapers_scythe";
        int needed = cfg().getInt("weapons." + path + ".hits-to-chain", 15);
        if (count >= needed) {
            streakCount.put(id, 0);
            Fx.chain(target, (int) (c(path + ".chain-seconds", w == Weapon.ENVY ? 5 : 3) * 20));
            Fx.actionBar(p, "<dark_purple>Chained!");
        } else {
            Fx.actionBar(p, "<dark_purple>Chain: <white>" + count + "<gray>/" + needed);
        }
    }

    private boolean soulLink(Player p, String path) {
        LivingEntity a = Fx.target(p, 10);
        if (a == null) { Fx.actionBar(p, "<gray>Look at a target to Soul Link it."); return true; }
        if (!cd.check(p, "soullink", "Soul Link")) return true;

        Player b = null;
        double best = 15 * 15;
        for (Player other : a.getWorld().getPlayers()) {
            if (other.equals(p) || other.equals(a) || other.isDead()) continue;
            double d = other.getLocation().distanceSquared(a.getLocation());
            if (d < best) { best = d; b = other; }
        }
        LivingEntity partner = b;
        if (partner == null) {
            // no second player: link with the nearest other mob instead
            for (Entity e : a.getNearbyEntities(10, 6, 10)) {
                if (e instanceof LivingEntity le && !e.equals(p) && !(e instanceof org.bukkit.entity.ArmorStand)) {
                    partner = le;
                    break;
                }
            }
        }
        if (partner == null) { Fx.actionBar(p, "<gray>Nothing nearby to link them with."); return true; }

        cd.set(p, "soullink", c(path + ".soul-link-cooldown", 60));
        long end = System.currentTimeMillis() + (long) (c(path + ".soul-link-seconds", 15) * 1000);
        links.put(a.getUniqueId(), partner.getUniqueId());
        links.put(partner.getUniqueId(), a.getUniqueId());
        linkEnds.put(a.getUniqueId(), end);
        linkEnds.put(partner.getUniqueId(), end);
        a.getWorld().playSound(a.getLocation(), Sound.ENTITY_WARDEN_HEARTBEAT, 2f, 0.6f);
        Fx.actionBar(p, "<dark_purple>Soul Linked <white>" + a.getName() + "</white> and <white>" + partner.getName());

        LivingEntity fa = a, fb = partner;
        Particle.DustOptions beam = Fx.dust(110, 0, 160, 1.0f);
        new BukkitRunnable() {
            @Override
            public void run() {
                boolean expired = System.currentTimeMillis() > end;
                if (expired || !fa.isValid() || !fb.isValid() || fa.getWorld() != fb.getWorld()) {
                    unlink(fa.getUniqueId());
                    cancel();
                    return;
                }
                Fx.line(fa.getLocation().add(0, 1, 0), fb.getLocation().add(0, 1, 0), beam);
            }
        }.runTaskTimer(plugin, 0, 4);
        return true;
    }

    private void unlink(UUID a) {
        UUID b = links.remove(a);
        linkEnds.remove(a);
        if (b != null) { links.remove(b); linkEnds.remove(b); }
    }

    /** Called from the damage listener. Shares damage to the linked partner. */
    public void onLinkedDamage(LivingEntity victim, double finalDamage) {
        if (sharingDamage) return;
        UUID partnerId = links.get(victim.getUniqueId());
        if (partnerId == null) return;
        Entity partner = Bukkit.getEntity(partnerId);
        if (!(partner instanceof LivingEntity le) || le.isDead()) { unlink(victim.getUniqueId()); return; }
        double share = c("reapers_scythe.soul-link-share", 0.5);
        sharingDamage = true;
        try {
            le.damage(finalDamage * share);
        } finally {
            sharingDamage = false;
        }
    }

    public void onEnvyKill(Player killer) {
        int kills = envyKills.merge(killer.getUniqueId(), 1, Integer::sum);
        int per = cfg().getInt("weapons.envy.kills-per-uppercut", 5);
        if (kills % per == 0) {
            int charges = uppercutCharges.merge(killer.getUniqueId(), 1, Integer::sum);
            Fx.actionBar(killer, "<dark_red>Uppercut ready! <gray>(" + charges + " charge" + (charges == 1 ? "" : "s") + ")");
            killer.playSound(killer.getLocation(), Sound.ENTITY_WITHER_SPAWN, 0.5f, 1.6f);
        } else {
            Fx.actionBar(killer, "<dark_red>Envy kills: <white>" + (kills % per) + "<gray>/" + per);
        }
    }

    private boolean uppercut(Player p) {
        int charges = uppercutCharges.getOrDefault(p.getUniqueId(), 0);
        if (charges <= 0) return false; // let the normal right-click happen
        LivingEntity t = Fx.target(p, 6);
        if (t == null) { Fx.actionBar(p, "<gray>Look at a target to Uppercut it."); return true; }
        uppercutCharges.put(p.getUniqueId(), charges - 1);

        t.setVelocity(new Vector(0, 1.6, 0));
        t.getWorld().playSound(t.getLocation(), Sound.ENTITY_PLAYER_ATTACK_KNOCKBACK, 2f, 0.5f);
        t.getWorld().spawnParticle(Particle.SWEEP_ATTACK, t.getLocation().add(0, 1, 0), 3);
        double dmg = c("envy.uppercut-damage", 8);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!t.isValid()) return;
            t.setVelocity(new Vector(0, -3.5, 0));
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (!t.isValid()) return;
                t.getWorld().spawnParticle(Particle.EXPLOSION, t.getLocation(), 2);
                t.getWorld().playSound(t.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 1f, 0.7f);
                t.damage(dmg, p);
                Fx.chain(t, 60);
            }, 8L);
        }, 16L);
        return true;
    }

    // ─────────────────────── Redline ───────────────────────

    private final Set<UUID> redlineCharging = new HashSet<>();
    private final Map<UUID, Long> redlineHeld = new HashMap<>();

    /** Still holding right-click: the hand is raised, or a right-click came in very recently. */
    private boolean holdingUse(Player p) {
        if (p.isHandRaised()) return true;
        Long last = redlineHeld.get(p.getUniqueId());
        return last != null && System.currentTimeMillis() - last < 300;
    }
    private final Map<UUID, Integer> redlineUses = new HashMap<>();
    private final Map<UUID, Long> redlineLastUse = new HashMap<>();

    private boolean redlineCharge(Player p, Weapon w) {
        boolean up = w == Weapon.REDLINE_ASCENDED;
        String path = up ? "redline_ascended." : "redline.";
        UUID id = p.getUniqueId();
        if (redlineCharging.contains(id)) return true;
        if (!cd.check(p, "redline", "Redline")) return true;
        redlineCharging.add(id);
        int chargeTicks = (int) (c(path + "charge-seconds", up ? 1.5 : 3) * 20);
        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_BEACON_ACTIVATE, 4f, 0.6f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WARDEN_SONIC_CHARGE, 4f, 0.8f);
        Fx.actionBar(p, "<red>Charging Redline... keep holding right-click");

        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || !Items.is(p.getInventory().getItemInMainHand(), w)
                        || (t > 2 && !holdingUse(p))) {
                    redlineCharging.remove(id);
                    if (p.isOnline()) Fx.actionBar(p, "<gray>Redline charge cancelled.");
                    cancel();
                    return;
                }
                t++;
                double radius = 1.6 * (1 - (double) t / chargeTicks) + 0.2;
                Location eye = p.getEyeLocation().add(p.getEyeLocation().getDirection().multiply(0.8));
                for (int i = 0; i < 6; i++) {
                    double a = Math.toRadians(t * 25 + i * 60);
                    Location pt = eye.clone().add(Math.cos(a) * radius, Math.sin(a) * radius * 0.6, Math.sin(a) * radius);
                    p.getWorld().spawnParticle(up ? Particle.SOUL_FIRE_FLAME : Particle.FLAME, pt, 1, 0, 0, 0, 0);
                }
                if (t % 10 == 0) p.getWorld().playSound(p.getLocation(), Sound.BLOCK_FIRE_AMBIENT, 4f, 0.5f + t / (float) chargeTicks);
                if (t >= chargeTicks) {
                    redlineCharging.remove(id);
                    cancel();
                    fireRedline(p, up, path);
                }
            }
        }.runTaskTimer(plugin, 1, 1);
        return true;
    }

    private void fireRedline(Player p, boolean up, String path) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        double window = c(path + "heat-window-seconds", 60) * 1000;
        Long last = redlineLastUse.get(id);
        int uses = (last != null && now - last < window) ? redlineUses.getOrDefault(id, 0) + 1 : 1;
        redlineUses.put(id, uses);
        redlineLastUse.put(id, now);
        double cooldown = Math.min(c(path + "max-cooldown", up ? 60 : 120), c(path + "base-cooldown", up ? 6 : 10) * uses);
        cd.set(p, "redline", cooldown);

        Location start = p.getEyeLocation();
        Vector dir = start.getDirection().normalize();
        double range = c(path + "beam-range", up ? 90 : 60);
        double dmg = c(path + "beam-damage", up ? 300 : 200);
        double width = up ? 1.4 : 0.8;
        Set<UUID> hit = new HashSet<>();
        Particle.DustOptions red = Fx.dust(255, 40, 0, 1.8f);
        for (double d = 0.5; d < range; d += 0.5) {
            Location pt = start.clone().add(dir.clone().multiply(d));
            p.getWorld().spawnParticle(Particle.DUST, pt, 1, 0, 0, 0, 0, red);
            if (((int) (d * 2)) % 3 == 0) p.getWorld().spawnParticle(Particle.FLAME, pt, 1, 0.05, 0.05, 0.05, 0.01);
            if (up && ((int) (d * 2)) % 2 == 0) p.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, pt, 2, 0.3, 0.3, 0.3, 0.01);
            for (Entity e : p.getWorld().getNearbyEntities(pt, width, width, width)) {
                if (e instanceof LivingEntity le && !e.equals(p) && !(e instanceof org.bukkit.entity.ArmorStand)
                        && hit.add(e.getUniqueId())) {
                    le.setFireTicks(up ? 200 : 100);
                    le.damage(dmg, p);
                }
            }
        }
        if (up) {
            Location end = start.clone().add(dir.clone().multiply(range));
            RayTraceResult blockHit = p.getWorld().rayTraceBlocks(start, dir, range, FluidCollisionMode.NEVER, true);
            // the explosion happens at the first wall, but the beam itself still goes through
            if (blockHit != null && blockHit.getHitPosition() != null) end = blockHit.getHitPosition().toLocation(p.getWorld());
            double boom = c(path + "explosion-damage", 12);
            p.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, end, 1);
            p.getWorld().playSound(end, Sound.ENTITY_GENERIC_EXPLODE, 4f, 0.5f);
            for (Entity e : p.getWorld().getNearbyEntities(end, 3, 3, 3)) {
                if (e instanceof LivingEntity le && !e.equals(p) && hit.add(e.getUniqueId())) {
                    le.damage(boom, p);
                    le.setFireTicks(200);
                }
            }
        }
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WARDEN_SONIC_BOOM, 5f, 0.7f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_GENERIC_EXPLODE, 5f, 0.6f);
        Fx.actionBar(p, "<red>Redline fired. <gray>Cooldown: <white>" + (int) cooldown + "s"
                + (uses > 1 ? " <dark_red>(overheating x" + uses + ")" : ""));
    }

    // ─────────────────────── Wings of Daedalus ───────────────────────

    public static boolean hasWings(Player p) {
        if (Items.is(p.getInventory().getChestplate(), Weapon.WINGS_OF_DAEDALUS)) return true;
        for (int i = 0; i < 9; i++) if (Items.is(p.getInventory().getItem(i), Weapon.WINGS_OF_DAEDALUS)) return true;
        return false;
    }

    public void onWingsSneak(Player p) {
        boolean worn = Items.is(p.getInventory().getChestplate(), Weapon.WINGS_OF_DAEDALUS);
        boolean onGround = ((org.bukkit.entity.Entity) p).isOnGround();
        if (!onGround) {
            if (!cd.check(p, "wings_dash", "Air dash")) return;
            cd.set(p, "wings_dash", c("wings_of_daedalus.dash-cooldown", 2));
            p.setVelocity(p.getEyeLocation().getDirection().normalize().multiply(c("wings_of_daedalus.dash-power", 2.0)));
            p.setFallDistance(0);
            p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation(), 25, 0.3, 0.3, 0.3, 0.08);
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_WIND_BURST, 1f, 1.3f);
        } else if (worn) {
            if (!cd.check(p, "wings_launch", "Launch")) return;
            cd.set(p, "wings_launch", c("wings_of_daedalus.launch-cooldown", 20));
            p.setVelocity(new Vector(0, 2.4, 0));
            p.getWorld().spawnParticle(Particle.GUST_EMITTER_SMALL, p.getLocation(), 1);
            p.getWorld().playSound(p.getLocation(), Sound.ENTITY_BREEZE_JUMP, 1.5f, 0.8f);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && !((org.bukkit.entity.Entity) p).isOnGround()) p.setGliding(true);
            }, 12L);
        }
    }

    /** Permanent Speed III while the wings are worn or in the hotbar. */
    public void wingsTick() {
        int amp = cfg().getInt("weapons.wings_of_daedalus.speed-level", 3) - 1;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (hasWings(p)) p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, 40, amp, true, false, true));
        }
    }

    // ─────────────────────── Puzzle ───────────────────────

    private boolean puzzleThrow(Player p) {
        if (!cd.check(p, "puzzle", "Puzzle")) return true;
        cd.set(p, "puzzle", c("puzzle.cooldown", 60));
        Snowball ball = p.launchProjectile(Snowball.class,
                p.getEyeLocation().getDirection().multiply(c("puzzle.throw-speed", 1.8)));
        ball.setItem(Items.create(Weapon.PUZZLE));
        ball.getPersistentDataContainer().set(puzzleKey, PersistentDataType.STRING, p.getUniqueId().toString());
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WITCH_THROW, 1f, 0.8f);
        new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (t++ > 100 || !ball.isValid()) { cancel(); return; }
                ball.getWorld().spawnParticle(Particle.ENCHANT, ball.getLocation(), 4, 0.1, 0.1, 0.1, 0.3);
            }
        }.runTaskTimer(plugin, 1, 1);
        return true;
    }

    /** Called when a thrown Puzzle lands. */
    public void onPuzzleHit(Projectile ball, Entity hitEntity) {
        String owner = ball.getPersistentDataContainer().get(puzzleKey, PersistentDataType.STRING);
        Player thrower = owner == null ? null : Bukkit.getPlayer(UUID.fromString(owner));
        ball.getWorld().spawnParticle(Particle.ENCHANT, ball.getLocation(), 60, 0.4, 0.4, 0.4, 1);
        if (!(hitEntity instanceof Player target) || (thrower != null && target.equals(thrower))) {
            if (thrower != null) Fx.actionBar(thrower, "<gray>The Puzzle missed.");
            return;
        }
        PlayerInventory inv = target.getInventory();
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < 36; i++) items.add(inv.getItem(i));
        Collections.shuffle(items, random);
        for (int i = 0; i < 36; i++) inv.setItem(i, items.get(i));
        target.getWorld().spawnParticle(Particle.ENCHANT, target.getLocation().add(0, 1, 0), 120, 0.5, 1, 0.5, 1);
        target.getWorld().playSound(target.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 2f, 0.5f);
        Fx.actionBar(target, "<aqua>The Puzzle rearranged your inventory!");
        if (thrower != null) Fx.actionBar(thrower, "<aqua>Rearranged <white>" + target.getName() + "'s<aqua> inventory");
    }

    // ─────────────────────── Mazeheart ───────────────────────

    private final Map<UUID, Integer> maceStreak = new HashMap<>();
    private final Map<UUID, Long> maceLastHit = new HashMap<>();
    private final Map<UUID, BukkitRunnable> crumbling = new HashMap<>();
    private final Map<UUID, String> glowPrevTeam = new HashMap<>();

    public void onMazeheartHit(Player p, LivingEntity target, boolean smash) {
        UUID id = p.getUniqueId();
        long now = System.currentTimeMillis();
        Long last = maceLastHit.get(id);
        int streak = (last != null && now - last < c("mazeheart.streak-gap-seconds", 4) * 1000)
                ? maceStreak.getOrDefault(id, 0) + 1 : 1;
        maceLastHit.put(id, now);
        maceStreak.put(id, streak);

        if (smash) {
            ripple(target.getLocation());
            Fx.stun(target, (int) (c("mazeheart.slam-stun-seconds", 1.5) * 20));
        }
        if (crumbling.containsKey(id)) return;
        int needed = cfg().getInt("weapons.mazeheart.hits-for-crumble", 3);
        if (streak >= needed) {
            maceStreak.put(id, 0);
            startCrumble(p);
        } else {
            Fx.actionBar(p, "<dark_green>Crumble: <white>" + streak + "<gray>/" + needed);
        }
    }

    private void ripple(Location center) {
        Particle.DustOptions white = Fx.dust(240, 240, 240, 1.4f);
        center.getWorld().playSound(center, Sound.ENTITY_GENERIC_EXPLODE, 0.8f, 1.4f);
        for (int ring = 1; ring <= 5; ring++) {
            int r = ring;
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                int points = 16 * r;
                for (int i = 0; i < points; i++) {
                    double a = Math.PI * 2 * i / points;
                    center.getWorld().spawnParticle(Particle.DUST,
                            center.clone().add(Math.cos(a) * r, 0.15, Math.sin(a) * r), 1, 0, 0, 0, 0, white);
                }
            }, ring * 2L);
        }
    }

    private void startCrumble(Player p) {
        ItemStack mace = p.getInventory().getItemInMainHand();
        if (!Items.is(mace, Weapon.MAZEHEART)) return;
        // remember the real levels, then double them
        StringBuilder orig = new StringBuilder();
        for (Map.Entry<org.bukkit.enchantments.Enchantment, Integer> e : mace.getEnchantments().entrySet()) {
            if (!orig.isEmpty()) orig.append(';');
            orig.append(e.getKey().getKey()).append('=').append(e.getValue());
        }
        var meta = mace.getItemMeta();
        meta.getPersistentDataContainer().set(crumbleKey, PersistentDataType.STRING, orig.toString());
        mace.setItemMeta(meta);
        for (Map.Entry<org.bukkit.enchantments.Enchantment, Integer> e : new HashMap<>(mace.getEnchantments()).entrySet()) {
            mace.addUnsafeEnchantment(e.getKey(), Math.min(255, e.getValue() * 2));
        }

        p.getWorld().playSound(p.getLocation(), Sound.BLOCK_DEEPSLATE_BREAK, 2f, 0.5f);
        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_WARDEN_ROAR, 0.8f, 1.4f);
        p.showTitle(net.kyori.adventure.title.Title.title(Items.text("<dark_red><bold>CRUMBLE"),
                Items.text("<gray>Enchantments doubled")));
        int ticks = (int) (c("mazeheart.crumble-seconds", 10) * 20);
        double radius = c("mazeheart.glow-radius", 30);
        double low = c("mazeheart.low-health-percent", 40) / 100.0;

        BukkitRunnable task = new BukkitRunnable() {
            int t = 0;

            @Override
            public void run() {
                if (!p.isOnline() || p.isDead() || (t += 10) > ticks) { endCrumble(p); return; }
                for (Player o : p.getWorld().getPlayers()) {
                    if (o.equals(p)) continue;
                    var attr = o.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
                    double max = attr != null ? attr.getValue() : 20;
                    boolean show = o.getLocation().distanceSquared(p.getLocation()) <= radius * radius
                            && o.getHealth() / max <= low;
                    setRedGlow(o, show);
                }
            }
        };
        crumbling.put(p.getUniqueId(), task);
        task.runTaskTimer(plugin, 0, 10);
    }

    public void endCrumble(Player p) {
        BukkitRunnable task = crumbling.remove(p.getUniqueId());
        if (task == null) return;
        try { task.cancel(); } catch (IllegalStateException ignored) { }
        for (ItemStack i : p.getInventory().getContents()) restoreCrumbled(i);
        restoreCrumbled(p.getItemOnCursor());
        for (UUID id : new ArrayList<>(glowPrevTeam.keySet())) {
            Player o = Bukkit.getPlayer(id);
            if (o != null) setRedGlow(o, false);
            else glowPrevTeam.remove(id);
        }
        if (p.isOnline()) Fx.actionBar(p, "<gray>Crumble has ended.");
    }

    /** Puts a crumbled mace's enchantments back to normal. */
    public void restoreCrumbled(ItemStack item) {
        if (item == null || !item.hasItemMeta()) return;
        var meta = item.getItemMeta();
        String orig = meta.getPersistentDataContainer().get(crumbleKey, PersistentDataType.STRING);
        if (orig == null) return;
        meta.getPersistentDataContainer().remove(crumbleKey);
        item.setItemMeta(meta);
        for (org.bukkit.enchantments.Enchantment e : new ArrayList<>(item.getEnchantments().keySet())) item.removeEnchantment(e);
        if (orig.isEmpty()) return;
        for (String part : orig.split(";")) {
            String[] kv = part.split("=");
            if (kv.length != 2) continue;
            NamespacedKey k = NamespacedKey.fromString(kv[0]);
            org.bukkit.enchantments.Enchantment e = k == null ? null : org.bukkit.Registry.ENCHANTMENT.get(k);
            if (e != null) item.addUnsafeEnchantment(e, Integer.parseInt(kv[1]));
        }
    }

    private void setRedGlow(Player o, boolean on) {
        org.bukkit.scoreboard.Scoreboard sb = Bukkit.getScoreboardManager().getMainScoreboard();
        org.bukkit.scoreboard.Team team = sb.getTeam("abyss_crumble");
        if (team == null) {
            team = sb.registerNewTeam("abyss_crumble");
            team.color(net.kyori.adventure.text.format.NamedTextColor.DARK_RED);
        }
        boolean glowing = glowPrevTeam.containsKey(o.getUniqueId());
        if (on && !glowing) {
            org.bukkit.scoreboard.Team prev = sb.getEntryTeam(o.getName());
            glowPrevTeam.put(o.getUniqueId(), prev == null ? "" : prev.getName());
            team.addEntry(o.getName());
            o.setGlowing(true);
        } else if (!on && glowing) {
            String prev = glowPrevTeam.remove(o.getUniqueId());
            team.removeEntry(o.getName());
            if (prev != null && !prev.isEmpty()) {
                org.bukkit.scoreboard.Team pt = sb.getTeam(prev);
                if (pt != null) pt.addEntry(o.getName());
            }
            o.setGlowing(false);
        }
    }

    // ─────────────────────── Scarlet Vow ───────────────────────

    public void scarletTick() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!Items.is(p.getInventory().getHelmet(), Weapon.SCARLET_VOW)) continue;
            p.getWorld().spawnParticle(Particle.DUST, p.getLocation().add(0, 2.2, 0), 2, 0.2, 0.05, 0.2, 0,
                    Fx.dust(200, 0, 20, 0.8f));
        }
    }

    public void onScarletKill(Player killer, boolean victimWasPlayer) {
        if (victimWasPlayer) {
            ItemStack crown = killer.getInventory().getHelmet();
            int kills = Items.scarletKills(crown) + 1;
            Items.applyScarletVow(crown, kills);
            killer.getInventory().setHelmet(crown);
            killer.getWorld().playSound(killer.getLocation(), Sound.ENTITY_WITHER_AMBIENT, 1f, 0.5f);
            Fx.actionBar(killer, "<dark_red>The crown feeds. <gray>(" + kills + " souls)");
        }
        var attr = killer.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        double max = attr != null ? attr.getValue() : 20;
        killer.setHealth(Math.min(max, killer.getHealth() + 8));
        killer.getWorld().spawnParticle(Particle.HEART, killer.getLocation().add(0, 2, 0), 5, 0.4, 0.3, 0.4);
    }

    // ─────────────────────── Aurora ───────────────────────

    private void auroraParticles(Location at) {
        for (int i = 0; i < 25; i++) {
            Color col = Color.fromRGB(
                    150 + ThreadLocalRandom.current().nextInt(100),
                    150 + ThreadLocalRandom.current().nextInt(100),
                    200 + ThreadLocalRandom.current().nextInt(55));
            at.getWorld().spawnParticle(Particle.DUST, at.clone().add(
                    ThreadLocalRandom.current().nextGaussian() * 0.4,
                    1 + ThreadLocalRandom.current().nextGaussian() * 0.5,
                    ThreadLocalRandom.current().nextGaussian() * 0.4), 1, 0, 0, 0, 0,
                    new Particle.DustOptions(col, 1.1f));
        }
        at.getWorld().spawnParticle(Particle.END_ROD, at.clone().add(0, 1, 0), 10, 0.3, 0.6, 0.3, 0.02);
    }

    private boolean auroraBlink(Player p) {
        if (!cd.check(p, "aurora_blink", "Blink")) return true;
        double range = c("aurora.blink-range", 8);
        Location eye = p.getEyeLocation();
        Vector dir = eye.getDirection().normalize();
        RayTraceResult hit = p.getWorld().rayTraceBlocks(eye, dir, range, FluidCollisionMode.NEVER, true);
        Location destEye = hit != null && hit.getHitPosition() != null
                ? hit.getHitPosition().toLocation(p.getWorld()).subtract(dir.clone().multiply(0.8))
                : eye.clone().add(dir.clone().multiply(range));
        Location dest = destEye.clone().subtract(0, p.getEyeHeight(), 0);
        dest.setYaw(p.getLocation().getYaw());
        dest.setPitch(p.getLocation().getPitch());
        if (!dest.getBlock().isPassable() || !dest.clone().add(0, 1, 0).getBlock().isPassable()) {
            Fx.actionBar(p, "<gray>No room to blink there.");
            return true;
        }
        cd.set(p, "aurora_blink", c("aurora.blink-cooldown", 6));
        auroraParticles(p.getLocation());
        p.teleport(dest);
        p.setFallDistance(0);
        auroraParticles(dest);
        p.getWorld().playSound(dest, Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.5f, 1.2f);
        return true;
    }

    private boolean auroraClones(Player p) {
        if (!cd.check(p, "aurora_clones", "Clones")) return true;
        cd.set(p, "aurora_clones", c("aurora.clone-cooldown", 45));
        int count = cfg().getInt("weapons.aurora.clone-count", 8);
        long life = (long) (c("aurora.clone-seconds", 12) * 20);

        ItemStack head = new ItemStack(Material.PLAYER_HEAD);
        SkullMeta sm = (SkullMeta) head.getItemMeta();
        sm.setOwningPlayer(p);
        head.setItemMeta(sm);

        Player enemy = null;
        double best = 20 * 20;
        for (Player o : p.getWorld().getPlayers()) {
            if (o.equals(p) || o.isDead() || o.getGameMode() == org.bukkit.GameMode.SPECTATOR) continue;
            double d = o.getLocation().distanceSquared(p.getLocation());
            if (d < best) { best = d; enemy = o; }
        }
        Player target = enemy;

        p.getWorld().playSound(p.getLocation(), Sound.ENTITY_ILLUSIONER_PREPARE_MIRROR, 1.5f, 1f);
        for (int i = 0; i < count; i++) {
            double angle = (Math.PI * 2 / count) * i;
            double ring = count > 5 ? 3 : 2;
            Location at = p.getLocation().add(Math.cos(angle) * ring, 0, Math.sin(angle) * ring);
            if (!at.getBlock().isPassable()) at = p.getLocation();
            auroraParticles(at);
            Zombie z = p.getWorld().spawn(at, Zombie.class, clone -> {
                clone.setAdult();
                clone.setShouldBurnInDay(false);
                clone.setCanPickupItems(false);
                clone.setPersistent(false);
                clone.customName(Items.text("<light_purple>" + p.getName()));
                clone.setCustomNameVisible(true);
                clone.getPersistentDataContainer().set(cloneOwnerKey, PersistentDataType.STRING, p.getUniqueId().toString());
                EntityEquipment eq = clone.getEquipment();
                eq.setHelmet(head.clone());
                eq.setChestplate(copy(p.getInventory().getChestplate()));
                eq.setLeggings(copy(p.getInventory().getLeggings()));
                eq.setBoots(copy(p.getInventory().getBoots()));
                eq.setItemInMainHand(new ItemStack(Material.DIAMOND_SWORD));
                eq.setHelmetDropChance(0f);
                eq.setChestplateDropChance(0f);
                eq.setLeggingsDropChance(0f);
                eq.setBootsDropChance(0f);
                eq.setItemInMainHandDropChance(0f);
                clone.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, (int) life, 1, false, false));
            });
            if (target != null) z.setTarget(target);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (z.isValid()) {
                    auroraParticles(z.getLocation());
                    z.remove();
                }
            }, life);
        }
        return true;
    }

    private static ItemStack copy(ItemStack i) {
        return i == null ? null : i.clone();
    }

    public UUID cloneOwner(Entity e) {
        String s = e.getPersistentDataContainer().get(cloneOwnerKey, PersistentDataType.STRING);
        if (s == null) return null;
        try { return UUID.fromString(s); } catch (IllegalArgumentException ex) { return null; }
    }

    // ─────────────────────── cleanup ───────────────────────

    public void shutdown() {
        for (UUID id : new ArrayList<>(crumbling.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) endCrumble(p);
        }
        for (var world : Bukkit.getWorlds()) {
            for (Zombie z : world.getEntitiesByClass(Zombie.class)) {
                if (cloneOwner(z) != null) z.remove();
            }
        }
    }

    public Cooldowns cooldowns() { return cd; }
}
