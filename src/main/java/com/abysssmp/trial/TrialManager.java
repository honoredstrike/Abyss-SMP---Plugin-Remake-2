package com.abysssmp.trial;

import com.abysssmp.AbyssSMP;
import com.abysssmp.util.Fx;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import org.bukkit.GameMode;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public final class TrialManager implements Listener {

    private final AbyssSMP plugin;
    private final Map<Weapon, TrialDefinition> definitions = new EnumMap<>(Weapon.class);
    private final List<TrialSession> sessions = new ArrayList<>();
    private final NamespacedKey mobKey;

    public TrialManager(AbyssSMP plugin) {
        this.plugin = plugin;
        this.mobKey = new NamespacedKey(plugin, "trial_mob");
        reload();
    }

    public void reload() {
        definitions.clear();
        ConfigurationSection trials = plugin.getConfig().getConfigurationSection("trials");
        if (trials == null) return;
        for (Weapon w : AltarManager.MENU) {
            TrialDefinition d = TrialDefinition.load(w, trials.getConfigurationSection(w.id()), plugin.getLogger());
            if (d != null) definitions.put(w, d);
        }
    }

    NamespacedKey mobKey() { return mobKey; }

    AltarManager altars() { return plugin.altars(); }

    public TrialDefinition definition(Weapon w) { return definitions.get(w); }

    public TrialSession sessionAt(Block altar) {
        for (TrialSession s : sessions) if (s.altar().equals(altar)) return s;
        return null;
    }

    public boolean runningFor(Weapon w) {
        for (TrialSession s : sessions) if (s.weapon() == w) return true;
        return false;
    }

    public void tryStart(Player p, Block altar, Weapon w) {
        TrialDefinition def = definitions.get(w);
        if (def == null) { Fx.actionBar(p, "<red>That trial isn't set up."); return; }
        if (altars().isClaimed(w)) {
            p.sendMessage(Items.text("<red>That superweapon was already claimed by " + altars().claimedBy(w) + "."));
            return;
        }
        if (runningFor(w)) { p.sendMessage(Items.text("<red>Someone is already doing that trial.")); return; }
        if (sessionAt(altar) != null) { p.sendMessage(Items.text("<red>A trial is already running at this altar.")); return; }
        for (TrialSession s : sessions) {
            if (s.involves(p.getUniqueId())) { p.sendMessage(Items.text("<red>You're already in a trial.")); return; }
        }

        List<Player> group = new ArrayList<>();
        for (Player o : altar.getWorld().getPlayers()) {
            if (o.getGameMode() == GameMode.SPECTATOR || o.isDead()) continue;
            if (o.getLocation().distanceSquared(altar.getLocation().add(0.5, 0.5, 0.5)) > 15 * 15) continue;
            boolean busy = false;
            for (TrialSession s : sessions) if (s.involves(o.getUniqueId())) busy = true;
            if (!busy) group.add(o);
        }
        if (!group.contains(p)) group.add(0, p);
        if (group.size() < def.requiredPlayers()) {
            p.sendMessage(Items.text("<red>This trial needs " + def.requiredPlayers()
                    + " players within 15 blocks of the altar."));
            return;
        }
        if (!def.hasOffering(p) && p.getGameMode() != GameMode.CREATIVE) {
            p.sendMessage(Items.text("<red>You don't have the full offering. Check the altar menu."));
            return;
        }
        if (p.getGameMode() != GameMode.CREATIVE) def.takeOffering(p);

        TrialSession session = new TrialSession(plugin, this, def, altar, p, group);
        sessions.add(session);
        session.begin();
    }

    void remove(TrialSession s) {
        sessions.remove(s);
    }

    public int stopAll() {
        int n = sessions.size();
        for (TrialSession s : new ArrayList<>(sessions)) s.forceStop();
        sessions.clear();
        return n;
    }

    // ───────── protect labyrinth blocks / stop pearl skipping ─────────

    private boolean mazeBlock(Block b) {
        for (TrialSession s : sessions) if (s.isMazeBlock(b)) return true;
        return false;
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (mazeBlock(e.getBlock())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        for (TrialSession s : sessions) {
            if (s.inMaze(e.getBlockPlaced().getLocation())) { e.setCancelled(true); return; }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::mazeBlock);
    }

    @EventHandler(ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent e) {
        String cause = e.getCause().name();
        if (!cause.equals("ENDER_PEARL") && !cause.equals("CHORUS_FRUIT") && !cause.equals("CONSUMABLE_EFFECT")) return;
        for (TrialSession s : sessions) {
            if (s.inMaze(e.getFrom())) {
                e.setCancelled(true);
                Fx.actionBar(e.getPlayer(), "<red>The labyrinth won't let you skip it.");
                return;
            }
        }
    }
}
