package com.abysssmp.trial;

import com.abysssmp.AbyssSMP;
import com.abysssmp.util.Fx;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockExplodeEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Placed altars, claimed weapons (saved in data.yml) and the altar menu. */
public final class AltarManager implements Listener {

    /** Order of the weapons in the menu. */
    static final Weapon[] MENU = {
            Weapon.REAPERS_SCYTHE, Weapon.REDLINE, Weapon.WINGS_OF_DAEDALUS, Weapon.PUZZLE, Weapon.MAZEHEART,
            Weapon.SCARLET_VOW, Weapon.AURORA, Weapon.TEMPEST, Weapon.QUAKITUS_TABLE
    };

    private final AbyssSMP plugin;
    private final File file;
    private final Set<String> altars = new HashSet<>();
    private final Map<Weapon, String> claimed = new EnumMap<>(Weapon.class);

    public AltarManager(AbyssSMP plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "data.yml");
        load();
    }

    // ───────────────────────── storage ─────────────────────────

    private static String key(Block b) {
        return b.getWorld().getName() + ";" + b.getX() + ";" + b.getY() + ";" + b.getZ();
    }

    public boolean isAltar(Block b) {
        return b != null && altars.contains(key(b));
    }

    public void load() {
        altars.clear();
        claimed.clear();
        if (!file.exists()) return;
        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        altars.addAll(y.getStringList("altars"));
        var sec = y.getConfigurationSection("claimed");
        if (sec != null) {
            for (String k : sec.getKeys(false)) {
                Weapon w = Weapon.byId(k);
                if (w != null) claimed.put(w, sec.getString(k));
            }
        }
    }

    public void save() {
        YamlConfiguration y = new YamlConfiguration();
        y.set("altars", new ArrayList<>(altars));
        for (Map.Entry<Weapon, String> e : claimed.entrySet()) y.set("claimed." + e.getKey().id(), e.getValue());
        try {
            plugin.getDataFolder().mkdirs();
            y.save(file);
        } catch (IOException ex) {
            plugin.getLogger().warning("Could not save data.yml: " + ex.getMessage());
        }
    }

    public String claimedBy(Weapon w) {
        return claimed.get(w);
    }

    public boolean isClaimed(Weapon w) {
        return plugin.getConfig().getBoolean("unique-weapons", true) && claimed.containsKey(w);
    }

    public void claim(Weapon w, String by) {
        claimed.put(w, by);
        save();
    }

    public boolean release(Weapon w) {
        boolean had = claimed.remove(w) != null;
        save();
        return had;
    }

    public List<Location> altarLocations() {
        List<Location> out = new ArrayList<>();
        for (String s : altars) {
            String[] p = s.split(";");
            World w = Bukkit.getWorld(p[0]);
            if (w == null) continue;
            out.add(new Location(w, Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3])));
        }
        return out;
    }

    // ───────────────────────── placing / breaking ─────────────────────────

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (!Items.is(e.getItemInHand(), Weapon.ALTAR)) return;
        altars.add(key(e.getBlockPlaced()));
        save();
        Location l = e.getBlockPlaced().getLocation().add(0.5, 1, 0.5);
        l.getWorld().spawnParticle(Particle.SCULK_SOUL, l, 30, 0.4, 0.4, 0.4, 0.02);
        l.getWorld().playSound(l, Sound.BLOCK_RESPAWN_ANCHOR_CHARGE, 1f, 0.6f);
        Fx.actionBar(e.getPlayer(), "<dark_aqua>Abyssal Altar placed. Right-click it to see the trials.");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!isAltar(b)) return;
        if (plugin.trials().sessionAt(b) != null) {
            e.setCancelled(true);
            Fx.actionBar(e.getPlayer(), "<red>You can't break an altar during a trial.");
            return;
        }
        altars.remove(key(b));
        save();
        e.setDropItems(false);
        b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), Items.create(Weapon.ALTAR));
    }

    @EventHandler(ignoreCancelled = true)
    public void onExplode(EntityExplodeEvent e) {
        e.blockList().removeIf(this::isAltar);
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockExplode(BlockExplodeEvent e) {
        e.blockList().removeIf(this::isAltar);
    }

    // ───────────────────────── clicking ─────────────────────────

    @EventHandler(priority = EventPriority.LOW)
    public void onClick(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND || e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        Block b = e.getClickedBlock();
        if (!isAltar(b)) return;
        Player p = e.getPlayer();
        // sneak-click with a block lets you place things on the altar (like the enchanted crafting table)
        if (p.isSneaking() && p.getInventory().getItemInMainHand().getType().isBlock()
                && !p.getInventory().getItemInMainHand().getType().isAir()) return;
        e.setCancelled(true);

        TrialSession running = plugin.trials().sessionAt(b);
        if (running != null) {
            if (!running.deliver(p)) Fx.actionBar(p, "<gray>A trial for " + running.weapon().displayName() + "<gray> is running here.");
            return;
        }
        openMenu(p, b);
    }

    public void openMenu(Player p, Block altar) {
        Menu holder = new Menu(altar);
        Inventory inv = Bukkit.createInventory(holder, 27, Items.text("<dark_purple><bold>Abyssal Altar"));
        holder.inv = inv;

        ItemStack filler = new ItemStack(Material.BLACK_STAINED_GLASS_PANE);
        ItemMeta fm = filler.getItemMeta();
        fm.displayName(Component.empty());
        fm.setHideTooltip(true);
        filler.setItemMeta(fm);
        for (int i = 0; i < 27; i++) inv.setItem(i, filler);

        for (int i = 0; i < MENU.length; i++) inv.setItem(9 + i, icon(p, MENU[i]));
        inv.setItem(21, envyIcon());
        inv.setItem(23, redlineAscendedIcon());
        p.openInventory(inv);
        p.playSound(p.getLocation(), Sound.BLOCK_ENDER_CHEST_OPEN, 0.8f, 0.7f);
    }

    private ItemStack icon(Player viewer, Weapon w) {
        ItemStack item = Items.create(w);
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        lore.add(Component.empty());

        TrialDefinition def = plugin.trials().definition(w);
        if (def == null) {
            lore.add(Items.text("<red>No trial set up in config.yml"));
        } else {
            lore.add(Items.text("<gold><bold>Offering"));
            for (Map.Entry<Material, Integer> e : def.offering().entrySet()) {
                int have = TrialDefinition.count(viewer.getInventory(), e.getKey());
                String col = have >= e.getValue() ? "<green>" : "<red>";
                lore.add(Items.text(col + " • " + e.getValue() + "x " + TrialStage.pretty(e.getKey().name())
                        + " <dark_gray>(" + have + ")"));
            }
            lore.add(Items.text("<gold><bold>Trials"));
            int n = 1;
            for (TrialStage s : def.stages()) {
                lore.add(Items.text("<gray> " + n++ + ". <white>" + plain(s.name()) + " <dark_gray>- <gray>" + s.describe()));
            }
            if (def.requiredPlayers() > 1) {
                lore.add(Items.text("<yellow>Needs " + def.requiredPlayers() + " players at the altar."));
            }
            lore.add(Component.empty());
            if (isClaimed(w)) {
                lore.add(Items.text("<red>Already claimed by " + claimedBy(w)));
            } else if (plugin.trials().runningFor(w)) {
                lore.add(Items.text("<red>Someone is doing this trial right now."));
            } else {
                lore.add(Items.text("<green><bold>Click to begin the trial"));
            }
        }
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack envyIcon() {
        ItemStack item = Items.create(Weapon.ENVY);
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        lore.add(Component.empty());
        lore.add(Items.text("<gold><bold>Ascension Ritual"));
        lore.add(Items.text("<gray>Drop the <dark_purple>Reaper's Scythe</dark_purple><gray> on the ground with"));
        lore.add(Items.text("<gray><white>8 Player Souls</white> around it and stand close by."));
        lore.add(Items.text("<gray>Player Soul = Enchanted Golden Apple + 8 Echo Shards."));
        if (isClaimed(Weapon.ENVY)) lore.add(Items.text("<red>Already claimed by " + claimedBy(Weapon.ENVY)));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private ItemStack redlineAscendedIcon() {
        ItemStack item = Items.create(Weapon.REDLINE_ASCENDED);
        ItemMeta meta = item.getItemMeta();
        List<Component> lore = new ArrayList<>(meta.lore() == null ? List.of() : meta.lore());
        lore.add(Component.empty());
        lore.add(Items.text("<gold><bold>Ascension"));
        lore.add(Items.text("<gray>1. Throw <white>used diamond/netherite weapons or armor</white>"));
        lore.add(Items.text("<gray>   into <white>sacred fires</white> (soul fire / soul campfire in the Nether)."));
        lore.add(Items.text("<gray>   " + plugin.getConfig().getInt("redline-upgrade.gear-per-soul", 3)
                + " pieces = 1 <gold>Blazing Soul</gold><gray>, then the fire goes out."));
        lore.add(Items.text("<gray>2. Place a <white>crafting table on top of this altar</white>."));
        lore.add(Items.text("<gray>3. Craft: <gold>Soul</gold> Beacon <gold>Soul</gold>"));
        lore.add(Items.text("<gray>          Gapple <red>Redline</red> Gapple"));
        lore.add(Items.text("<gray>          <gold>Soul</gold> Pigstep <gold>Soul</gold>"));
        if (isClaimed(Weapon.REDLINE_ASCENDED)) lore.add(Items.text("<red>Already claimed by " + claimedBy(Weapon.REDLINE_ASCENDED)));
        meta.lore(lore);
        item.setItemMeta(meta);
        return item;
    }

    private static String plain(String mini) {
        return net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer.plainText().serialize(Items.text(mini));
    }

    @EventHandler
    public void onMenuClick(InventoryClickEvent e) {
        if (!(e.getInventory().getHolder() instanceof Menu menu)) return;
        e.setCancelled(true);
        if (!(e.getWhoClicked() instanceof Player p)) return;
        if (e.getClickedInventory() != menu.inv) return;
        int slot = e.getRawSlot() - 9;
        if (slot < 0 || slot >= MENU.length) return;
        p.closeInventory();
        plugin.trials().tryStart(p, menu.altar, MENU[slot]);
    }

    @EventHandler
    public void onMenuDrag(InventoryDragEvent e) {
        if (e.getInventory().getHolder() instanceof Menu) e.setCancelled(true);
    }

    static final class Menu implements InventoryHolder {
        final Block altar;
        Inventory inv;

        Menu(Block altar) { this.altar = altar; }

        @Override
        public Inventory getInventory() { return inv; }
    }
}
