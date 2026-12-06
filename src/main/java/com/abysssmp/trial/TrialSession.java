package com.abysssmp.trial;

import com.abysssmp.AbyssSMP;
import com.abysssmp.util.Fx;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeInstance;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/** A trial that is currently running at an altar. */
public final class TrialSession {

    private final AbyssSMP plugin;
    private final TrialManager manager;
    private final TrialDefinition def;
    private final Block altar;
    private final UUID leader;
    private final String leaderName;
    private final Set<UUID> participants = new LinkedHashSet<>();
    private final Set<UUID> mobs = new HashSet<>();
    private final BossBar bar;
    private final Random random = new Random();
    private final NamespacedKey mobKey;

    private BukkitTask task;
    private int stageIndex = -1;
    private long stageEnds;
    private int wave;
    private int delivered;
    private UUID bossId;
    private int tick;
    private Maze maze;
    private boolean finished;

    TrialSession(AbyssSMP plugin, TrialManager manager, TrialDefinition def, Block altar, Player leader, List<Player> group) {
        this.plugin = plugin;
        this.manager = manager;
        this.def = def;
        this.altar = altar;
        this.leader = leader.getUniqueId();
        this.leaderName = leader.getName();
        this.mobKey = manager.mobKey();
        for (Player p : group) participants.add(p.getUniqueId());
        this.bar = BossBar.bossBar(Component.empty(), 1f, BossBar.Color.PURPLE, BossBar.Overlay.PROGRESS);
    }

    // ───────────────────────── lifecycle ─────────────────────────

    void begin() {
        for (Player p : players()) {
            p.showBossBar(bar);
            p.showTitle(Title.title(Items.text(def.weapon().displayName()),
                    Items.text("<gray>The trial begins..."),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(2), Duration.ofMillis(500))));
            p.playSound(p.getLocation(), Sound.BLOCK_END_PORTAL_SPAWN, 0.6f, 1.2f);
        }
        altar.getWorld().strikeLightningEffect(altarTop());
        nextStage();
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 10L, 10L);
    }

    private void nextStage() {
        cleanupStage();
        stageIndex++;
        if (stageIndex >= def.stages().size()) {
            complete();
            return;
        }
        TrialStage s = stage();
        stageEnds = System.currentTimeMillis() + s.timeSeconds() * 1000L;
        wave = 0;
        delivered = 0;
        bossId = null;
        tick = 0;

        for (Player p : players()) {
            p.showTitle(Title.title(
                    Items.text("<light_purple>Trial " + (stageIndex + 1) + "/" + def.stages().size()),
                    Items.text(s.name().startsWith("<") ? s.name() : "<white>" + s.name()),
                    Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(2), Duration.ofMillis(400))));
            p.sendMessage(Items.text("<dark_purple>[Trial] <white>" + s.describe() + " <gray>(" + s.timeSeconds() + "s)"));
            p.playSound(p.getLocation(), Sound.EVENT_RAID_HORN, 0.8f, 1.2f);
        }

        switch (s.type()) {
            case WAVES -> spawnWave();
            case BOSS -> spawnBoss();
            case MAZE -> startMaze();
            case COLLECT -> {
                for (Player p : players())
                    p.sendMessage(Items.text("<gray>Right-click the altar while holding <white>"
                            + TrialStage.pretty(s.material().name()) + "</white> to hand it in."));
            }
        }
        updateBar();
    }

    private void tick() {
        if (finished) return;
        tick++;
        TrialStage s = stage();

        // keep track of who is still taking part
        double radius = plugin.getConfig().getDouble("trial-radius", 40);
        participants.removeIf(id -> {
            Player p = Bukkit.getPlayer(id);
            if (p == null || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) return true;
            if (p.getWorld() != altar.getWorld()) return true;
            Location l = p.getLocation();
            double dx = l.getX() - altar.getX(), dz = l.getZ() - altar.getZ();
            if (dx * dx + dz * dz > radius * radius) {
                p.sendMessage(Items.text("<red>You left the trial area."));
                p.hideBossBar(bar);
                return true;
            }
            return false;
        });
        if (participants.isEmpty()) { fail("everyone fell or left"); return; }
        if (System.currentTimeMillis() > stageEnds) { fail("time ran out"); return; }

        switch (s.type()) {
            case WAVES -> {
                pruneMobs();
                retarget();
                if (mobs.isEmpty()) {
                    if (wave >= s.waves()) { nextStage(); return; }
                    spawnWave();
                }
            }
            case BOSS -> {
                Entity boss = bossId == null ? null : Bukkit.getEntity(bossId);
                if (!(boss instanceof LivingEntity lb) || lb.isDead() || !lb.isValid()) { nextStage(); return; }
                pruneMobs();
                retarget();
                // keep the boss from wandering off
                if (lb.getLocation().distanceSquared(altarTop()) > 30 * 30) lb.teleport(spawnPoint(6));
                if (tick % 12 == 0) bossSpecial(lb, s.special());
            }
            case COLLECT -> {
                if (delivered >= s.amount()) { nextStage(); return; }
            }
            case MAZE -> {
                if (maze == null) { nextStage(); return; }
                for (Player p : players()) {
                    if (maze.onGoal(p.getLocation())) {
                        broadcast("<green>" + p.getName() + " escaped the labyrinth!");
                        nextStage();
                        return;
                    }
                    if (!maze.inside(p.getLocation())) p.teleport(maze.start());
                }
            }
        }
        updateBar();
    }

    private void complete() {
        finished = true;
        cleanupStage();
        if (task != null) task.cancel();
        Location top = altarTop();
        World w = top.getWorld();
        w.strikeLightningEffect(top);
        w.spawnParticle(Particle.TOTEM_OF_UNDYING, top, 200, 0.5, 1, 0.5, 0.4);
        w.playSound(top, Sound.UI_TOAST_CHALLENGE_COMPLETE, 2f, 1f);

        Weapon weapon = def.weapon();
        if (weapon == Weapon.TEMPEST) {
            w.dropItem(top, Items.create(Weapon.CHARGED_BLAZE_ROD));
            w.dropItem(top, Items.create(Weapon.CHARGED_STRING));
            broadcastAll("<dark_purple>[Abyss] <white>" + leaderName + "'s group passed the Trials of the "
                    + weapon.displayName() + "<white>! Drop the charged Blaze Rod and String on an altar to forge it.");
        } else {
            w.dropItem(top, Items.create(weapon));
            broadcastAll("<dark_purple>[Abyss] <white>" + leaderName + " has claimed " + weapon.displayName() + "<white>!");
        }
        manager.altars().claim(weapon, leaderName);
        for (Player p : players()) {
            p.showTitle(Title.title(Items.text("<gold><bold>TRIAL COMPLETE"), Items.text(weapon.displayName()),
                    Title.Times.times(Duration.ofMillis(300), Duration.ofSeconds(3), Duration.ofMillis(800))));
        }
        end();
    }

    void fail(String reason) {
        if (finished) return;
        finished = true;
        if (task != null) task.cancel();
        cleanupStage();
        broadcast("<red>The trial of " + def.weapon().displayName() + "<red> failed: " + reason + ".");
        for (Player p : players()) p.playSound(p.getLocation(), Sound.ENTITY_WITHER_DEATH, 0.5f, 0.6f);
        if (plugin.getConfig().getBoolean("refund-on-fail", false)) {
            Player l = Bukkit.getPlayer(leader);
            if (l != null) def.refund(l);
        }
        end();
    }

    private void end() {
        for (UUID id : allEverJoined) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.hideBossBar(bar);
        }
        manager.remove(this);
    }

    private final Set<UUID> allEverJoined = new HashSet<>();

    // ───────────────────────── stages ─────────────────────────

    private void spawnWave() {
        TrialStage s = stage();
        wave++;
        int count = s.perWave() + Math.max(0, participants.size() - 1) * (s.perWave() / 2);
        for (int i = 0; i < count; i++) {
            LivingEntity mob = spawnMob(s.mob(), s.mob() == EntityType.PHANTOM ? 8 : 0);
            if (mob == null) continue;
            AttributeInstance hp = mob.getAttribute(Attribute.MAX_HEALTH);
            if (hp != null) {
                hp.setBaseValue(hp.getBaseValue() * s.healthMultiplier());
                mob.setHealth(hp.getValue());
            }
        }
        broadcast("<dark_purple>[Trial] <gray>Wave <white>" + wave + "<gray>/" + s.waves());
    }

    private void spawnBoss() {
        TrialStage s = stage();
        LivingEntity boss = spawnMob(s.mob(), s.mob() == EntityType.PHANTOM ? 8 : 0);
        if (boss == null) { nextStage(); return; }
        bossId = boss.getUniqueId();
        boss.customName(Items.text(s.name()));
        boss.setCustomNameVisible(true);
        boss.setGlowing(true);
        double hpScale = 1 + Math.max(0, participants.size() - 1) * 0.5;
        AttributeInstance hp = boss.getAttribute(Attribute.MAX_HEALTH);
        if (hp != null) {
            hp.setBaseValue(Math.min(1024, s.health() * hpScale));
            boss.setHealth(hp.getValue());
        }
        AttributeInstance dmg = boss.getAttribute(Attribute.ATTACK_DAMAGE);
        if (dmg != null) dmg.setBaseValue(s.damage());
        AttributeInstance kb = boss.getAttribute(Attribute.KNOCKBACK_RESISTANCE);
        if (kb != null) kb.setBaseValue(0.8);
        boss.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
        boss.getWorld().strikeLightningEffect(boss.getLocation());
        boss.getWorld().playSound(boss.getLocation(), Sound.ENTITY_WITHER_SPAWN, 1f, 0.8f);
    }

    private void bossSpecial(LivingEntity boss, String special) {
        Player target = nearestParticipant(boss.getLocation());
        if (target == null) return;
        World w = boss.getWorld();
        switch (special) {
            case "chains" -> {
                if (target.getLocation().distanceSquared(boss.getLocation()) < 12 * 12) {
                    Fx.chain(target, 40);
                    target.sendMessage(Items.text("<dark_purple>The boss chains you in place!"));
                }
            }
            case "blink" -> {
                Location behind = target.getLocation().subtract(target.getLocation().getDirection().setY(0).normalize().multiply(2));
                if (behind.getBlock().isPassable() && behind.clone().add(0, 1, 0).getBlock().isPassable()) {
                    w.spawnParticle(Particle.PORTAL, boss.getLocation(), 60, 0.4, 1, 0.4);
                    boss.teleport(behind);
                    w.playSound(behind, Sound.ENTITY_ENDERMAN_TELEPORT, 1f, 0.8f);
                }
            }
            case "summon" -> {
                for (int i = 0; i < 2; i++) spawnMob(boss.getType(), boss.getType() == EntityType.PHANTOM ? 6 : 0);
                w.playSound(boss.getLocation(), Sound.ENTITY_EVOKER_PREPARE_SUMMON, 1f, 1f);
            }
            case "lightning" -> {
                Location at = target.getLocation();
                w.spawnParticle(Particle.ELECTRIC_SPARK, at.clone().add(0, 0.2, 0), 40, 1, 0.1, 1, 0);
                Bukkit.getScheduler().runTaskLater(plugin, () -> w.strikeLightning(at), 20L);
            }
            case "leap" -> {
                Vector dir = target.getLocation().toVector().subtract(boss.getLocation().toVector());
                if (dir.lengthSquared() < 0.01) return;
                boss.setVelocity(dir.normalize().multiply(1.4).setY(0.8));
                w.playSound(boss.getLocation(), Sound.ENTITY_RAVAGER_ROAR, 1f, 1f);
            }
            case "clones" -> {
                w.playSound(boss.getLocation(), Sound.ENTITY_ILLUSIONER_MIRROR_MOVE, 1.5f, 1f);
                for (int i = 0; i < 2; i++) {
                    LivingEntity clone = spawnMob(boss.getType(), 0);
                    if (clone == null) continue;
                    clone.customName(boss.customName());
                    AttributeInstance hp = clone.getAttribute(Attribute.MAX_HEALTH);
                    if (hp != null) { hp.setBaseValue(10); clone.setHealth(10); }
                    w.spawnParticle(Particle.END_ROD, clone.getLocation().add(0, 1, 0), 20, 0.3, 0.6, 0.3, 0.02);
                    Bukkit.getScheduler().runTaskLater(plugin, () -> { if (clone.isValid()) clone.remove(); }, 200L);
                }
                Location to = spawnPoint(5);
                boss.teleport(to);
            }
            default -> { }
        }
    }

    private void startMaze() {
        maze = Maze.build(altarTop(), stage().size(), random);
        for (Player p : players()) {
            p.teleport(maze.start());
            p.addPotionEffect(new PotionEffect(PotionEffectType.NIGHT_VISION, stage().timeSeconds() * 20, 0, false, false));
            p.sendMessage(Items.text("<dark_green>Find the <gold>gold block</gold> to escape the labyrinth!"));
        }
    }

    /** Called when someone right-clicks the altar during a COLLECT stage. */
    boolean deliver(Player p) {
        TrialStage s = stage();
        if (finished || s == null || s.type() != TrialStage.Type.COLLECT) return false;
        if (!participants.contains(p.getUniqueId())) return false;
        int have = TrialDefinition.count(p.getInventory(), s.material());
        int need = s.amount() - delivered;
        int give = Math.min(have, need);
        if (give <= 0) {
            Fx.actionBar(p, "<red>You don't have any " + TrialStage.pretty(s.material().name()) + ".");
            return true;
        }
        TrialDefinition.take(p.getInventory(), s.material(), give);
        delivered += give;
        altar.getWorld().playSound(altarTop(), Sound.BLOCK_ENCHANTMENT_TABLE_USE, 1f, 1.2f);
        altar.getWorld().spawnParticle(Particle.ENCHANT, altarTop(), 40, 0.4, 0.6, 0.4, 0.8);
        Fx.actionBar(p, "<green>Handed in " + give + " <gray>(" + delivered + "/" + s.amount() + ")");
        updateBar();
        return true;
    }

    private void cleanupStage() {
        for (UUID id : mobs) {
            Entity e = Bukkit.getEntity(id);
            if (e != null) e.remove();
        }
        mobs.clear();
        if (bossId != null) {
            Entity e = Bukkit.getEntity(bossId);
            if (e != null && e.isValid()) e.remove();
        }
        if (maze != null) {
            for (Player p : players()) {
                if (maze.inside(p.getLocation())) {
                    p.teleport(altarTop().add(0, 0.5, 0));
                    p.removePotionEffect(PotionEffectType.NIGHT_VISION);
                }
            }
            maze.restore();
            maze = null;
        }
    }

    // ───────────────────────── helpers ─────────────────────────

    private LivingEntity spawnMob(EntityType type, int extraY) {
        Location at = spawnPoint(4 + random.nextInt(6)).add(0, extraY, 0);
        Entity e = at.getWorld().spawnEntity(at, type);
        if (!(e instanceof LivingEntity le)) { e.remove(); return null; }
        le.setRemoveWhenFarAway(false);
        // trial mobs shouldn't burn up in daylight
        le.addPotionEffect(new PotionEffect(PotionEffectType.FIRE_RESISTANCE, PotionEffect.INFINITE_DURATION, 0, false, false));
        le.getPersistentDataContainer().set(mobKey, PersistentDataType.STRING, def.weapon().id());
        mobs.add(le.getUniqueId());
        if (le instanceof Mob m) {
            Player t = nearestParticipant(at);
            if (t != null) m.setTarget(t);
        }
        return le;
    }

    /** A safe spot on the ground near the altar. */
    private Location spawnPoint(double radius) {
        World w = altar.getWorld();
        for (int attempt = 0; attempt < 12; attempt++) {
            double a = random.nextDouble() * Math.PI * 2;
            int x = (int) Math.floor(altar.getX() + 0.5 + Math.cos(a) * radius);
            int z = (int) Math.floor(altar.getZ() + 0.5 + Math.sin(a) * radius);
            for (int dy = 4; dy >= -4; dy--) {
                Block feet = w.getBlockAt(x, altar.getY() + dy, z);
                if (feet.isPassable() && feet.getRelative(0, 1, 0).isPassable()
                        && feet.getRelative(0, -1, 0).getType().isSolid() && !feet.isLiquid()) {
                    return feet.getLocation().add(0.5, 0, 0.5);
                }
            }
        }
        return altarTop();
    }

    private void pruneMobs() {
        mobs.removeIf(id -> {
            Entity e = Bukkit.getEntity(id);
            return e == null || e.isDead() || !e.isValid();
        });
    }

    private void retarget() {
        if (tick % 4 != 0) return;
        for (UUID id : mobs) {
            if (Bukkit.getEntity(id) instanceof Mob m) {
                if (m.getTarget() == null || !participants.contains(m.getTarget().getUniqueId())) {
                    Player t = nearestParticipant(m.getLocation());
                    if (t != null) m.setTarget(t);
                }
            }
        }
    }

    private Player nearestParticipant(Location from) {
        Player best = null;
        double bestD = Double.MAX_VALUE;
        for (Player p : players()) {
            if (p.getWorld() != from.getWorld()) continue;
            double d = p.getLocation().distanceSquared(from);
            if (d < bestD) { bestD = d; best = p; }
        }
        return best;
    }

    private void updateBar() {
        TrialStage s = stage();
        if (s == null) return;
        long left = Math.max(0, (stageEnds - System.currentTimeMillis()) / 1000);
        String info;
        float progress;
        switch (s.type()) {
            case WAVES -> {
                info = "Wave " + wave + "/" + s.waves() + " – " + mobs.size() + " left";
                progress = s.waves() == 0 ? 1f : (float) Math.max(0, wave - 1) / s.waves();
            }
            case BOSS -> {
                Entity e = bossId == null ? null : Bukkit.getEntity(bossId);
                if (e instanceof LivingEntity lb) {
                    AttributeInstance hp = lb.getAttribute(Attribute.MAX_HEALTH);
                    double max = hp != null ? hp.getValue() : 20;
                    progress = (float) Math.max(0, Math.min(1, lb.getHealth() / max));
                    info = (int) Math.ceil(lb.getHealth()) + " HP";
                } else { progress = 0; info = "defeated"; }
            }
            case COLLECT -> {
                info = delivered + "/" + s.amount() + " " + TrialStage.pretty(s.material().name());
                progress = (float) delivered / s.amount();
            }
            case MAZE -> { info = "Find the gold block"; progress = 1f; }
            default -> { info = ""; progress = 1f; }
        }
        bar.name(Items.text(def.weapon().displayName() + " <gray>Trial " + (stageIndex + 1) + "/"
                + def.stages().size() + " <dark_gray>| <white>" + stripName(s.name()) + " <dark_gray>| <gray>"
                + info + " <dark_gray>| <yellow>" + left + "s"));
        bar.progress(Math.max(0f, Math.min(1f, progress)));
        for (Player p : players()) p.showBossBar(bar);
    }

    private static String stripName(String mini) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText()
                .serialize(Items.text(mini));
    }

    private List<Player> players() {
        List<Player> list = new ArrayList<>();
        for (UUID id : participants) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) { list.add(p); allEverJoined.add(id); }
        }
        return list;
    }

    private void broadcast(String mini) {
        for (Player p : players()) p.sendMessage(Items.text(mini));
    }

    private static void broadcastAll(String mini) {
        Bukkit.broadcast(Items.text(mini));
    }

    private TrialStage stage() {
        return stageIndex >= 0 && stageIndex < def.stages().size() ? def.stages().get(stageIndex) : null;
    }

    Location altarTop() {
        return altar.getLocation().add(0.5, 1.2, 0.5);
    }

    // ───────────────────────── getters ─────────────────────────

    public Block altar() { return altar; }
    public Weapon weapon() { return def.weapon(); }
    public boolean involves(UUID player) { return participants.contains(player); }
    public boolean isMazeBlock(Block b) { return maze != null && maze.contains(b); }
    public boolean inMaze(Location l) { return maze != null && maze.inside(l); }

    void forceStop() {
        fail("stopped by an admin");
    }
}
