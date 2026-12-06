package com.abysssmp.trial;

import com.abysssmp.AbyssSMP;
import com.abysssmp.util.Fx;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.Lightable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityCombustEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.CraftItemEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.inventory.CraftingInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.RecipeChoice;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Redline's upgrade, from the wiki:
 *  1. Throw used player gear (weapons and armor) into sacred fires to get Blazing Souls.
 *     A sacred fire is soul fire or a lit soul campfire (in the Nether by default).
 *     Each fire gives one soul and then goes out, so you need four fires.
 *  2. Put 4 Blazing Souls, a Beacon, a Pigstep disc, Redline and 2 Enchanted Golden Apples
 *     in an enchanted crafting table: a crafting table placed on top of an Abyssal Altar.
 *
 *       Soul   Beacon  Soul
 *       Gapple Redline Gapple
 *       Soul   Pigstep Soul
 */
public final class RedlineUpgrade implements Listener, Runnable {

    private final AbyssSMP plugin;
    private final NamespacedKey recipeKey;
    private final Map<Block, Integer> fireProgress = new HashMap<>();

    public RedlineUpgrade(AbyssSMP plugin) {
        this.plugin = plugin;
        this.recipeKey = new NamespacedKey(plugin, "redline_ascended");
    }

    private int cfgInt(String k, int def) { return plugin.getConfig().getInt("redline-upgrade." + k, def); }
    private boolean cfgBool(String k, boolean def) { return plugin.getConfig().getBoolean("redline-upgrade." + k, def); }

    // ───────────────────────── recipe ─────────────────────────

    public void registerRecipe() {
        Bukkit.removeRecipe(recipeKey);
        ShapedRecipe r = new ShapedRecipe(recipeKey, Items.create(Weapon.REDLINE_ASCENDED));
        r.shape("SBS", "GRG", "SPS");
        r.setIngredient('S', new RecipeChoice.MaterialChoice(Weapon.BLAZING_SOUL.material()));
        r.setIngredient('B', Material.BEACON);
        r.setIngredient('G', Material.ENCHANTED_GOLDEN_APPLE);
        r.setIngredient('R', new RecipeChoice.MaterialChoice(Weapon.REDLINE.material()));
        r.setIngredient('P', Material.MUSIC_DISC_PIGSTEP);
        Bukkit.addRecipe(r);
    }

    private boolean isOurRecipe(org.bukkit.inventory.Recipe recipe) {
        return recipe instanceof ShapedRecipe sr && sr.getKey().equals(recipeKey);
    }

    /** True when the matrix really holds Redline and real Blazing Souls, at an enchanted crafting table. */
    private boolean valid(CraftingInventory inv) {
        ItemStack[] m = inv.getMatrix();
        if (m.length < 9) return false;
        for (int i : new int[]{0, 2, 6, 8}) if (!Items.is(m[i], Weapon.BLAZING_SOUL)) return false;
        if (!Items.is(m[4], Weapon.REDLINE)) return false;
        Location loc = inv.getLocation();
        if (loc == null) return false;
        Block below = loc.getBlock().getRelative(0, -1, 0);
        return loc.getBlock().getType() == Material.CRAFTING_TABLE && plugin.altars().isAltar(below);
    }

    @EventHandler
    public void onPrepare(PrepareItemCraftEvent e) {
        if (!isOurRecipe(e.getRecipe())) return;
        CraftingInventory inv = e.getInventory();
        if (!valid(inv)) {
            inv.setResult(null);
            return;
        }
        if (plugin.altars().isClaimed(Weapon.REDLINE_ASCENDED)) {
            inv.setResult(null);
            return;
        }
        // keep the old Redline's enchantments (only ever going up)
        ItemStack result = Items.create(Weapon.REDLINE_ASCENDED);
        for (Map.Entry<Enchantment, Integer> en : inv.getMatrix()[4].getEnchantments().entrySet()) {
            if (result.getEnchantmentLevel(en.getKey()) < en.getValue()) result.addUnsafeEnchantment(en.getKey(), en.getValue());
        }
        inv.setResult(result);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onCraft(CraftItemEvent e) {
        if (!isOurRecipe(e.getRecipe())) return;
        if (!valid(e.getInventory()) || !(e.getWhoClicked() instanceof Player p)) {
            e.setCancelled(true);
            return;
        }
        plugin.altars().release(Weapon.REDLINE);
        plugin.altars().claim(Weapon.REDLINE_ASCENDED, p.getName());
        Location at = e.getInventory().getLocation();
        if (at != null) {
            Location c = at.clone().add(0.5, 1, 0.5);
            c.getWorld().strikeLightningEffect(c);
            c.getWorld().spawnParticle(Particle.SOUL_FIRE_FLAME, c, 150, 0.5, 1, 0.5, 0.1);
            c.getWorld().playSound(c, Sound.MUSIC_DISC_PIGSTEP, 1f, 1f);
        }
        Bukkit.broadcast(Items.text("<dark_purple>[Abyss] <white>" + p.getName()
                + " has ascended Redline into ").append(Items.text(Weapon.REDLINE_ASCENDED.displayName())));
    }

    // ───────────────────────── sacred fires ─────────────────────────

    /** Used weapon or armor, diamond or better by default, not a custom item. */
    private boolean isUsedGear(ItemStack i) {
        if (i == null || Items.get(i) != null) return false;
        String n = i.getType().name();
        boolean special = n.equals("MACE") || n.equals("TRIDENT") || n.equals("BOW") || n.equals("CROSSBOW");
        boolean gear = special || n.endsWith("_SWORD") || n.endsWith("_AXE") || n.endsWith("_SPEAR")
                || n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS");
        if (!gear) return false;
        if (cfgBool("require-diamond-or-better", true) && !special
                && !n.startsWith("DIAMOND_") && !n.startsWith("NETHERITE_")) return false;
        ItemMeta meta = i.getItemMeta();
        return !cfgBool("require-used", true) || (meta instanceof Damageable d && d.hasDamage());
    }

    private Block sacredFireAt(Location l) {
        for (Block b : new Block[]{l.getBlock(), l.clone().subtract(0, 0.3, 0).getBlock()}) {
            if (cfgBool("require-nether", true) && b.getWorld().getEnvironment() != World.Environment.NETHER) return null;
            if (b.getType() == Material.SOUL_FIRE) return b;
            if (b.getType() == Material.SOUL_CAMPFIRE && b.getBlockData() instanceof Lightable lit && lit.isLit()) return b;
        }
        return null;
    }

    @Override
    public void run() {
        for (World w : Bukkit.getWorlds()) {
            if (cfgBool("require-nether", true) && w.getEnvironment() != World.Environment.NETHER) continue;
            for (Item item : w.getEntitiesByClass(Item.class)) {
                if (!item.isValid() || !isUsedGear(item.getItemStack())) continue;
                Block fire = sacredFireAt(item.getLocation());
                if (fire != null) offer(item, fire);
            }
        }
    }

    // soul fire burns items fast, so catch them before they burn
    @EventHandler(ignoreCancelled = true)
    public void onItemBurn(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Item item)) return;
        if (!isUsedGear(item.getItemStack())) return;
        Block fire = sacredFireAt(item.getLocation());
        if (fire == null) return;
        e.setCancelled(true);
        item.setFireTicks(0);
        offer(item, fire);
    }

    @EventHandler(ignoreCancelled = true)
    public void onItemCombust(EntityCombustEvent e) {
        if (e.getEntity() instanceof Item item && isUsedGear(item.getItemStack())
                && sacredFireAt(item.getLocation()) != null) {
            e.setCancelled(true);
        }
    }

    private void offer(Item item, Block fire) {
        if (!item.isValid()) return;
        int needed = cfgInt("gear-per-soul", 3);
        int amount = item.getItemStack().getAmount();
        UUID throwerId = item.getThrower();
        Player thrower = throwerId == null ? null : Bukkit.getPlayer(throwerId);
        item.remove();

        int progress = fireProgress.merge(fire, amount, Integer::sum);
        Location c = fire.getLocation().add(0.5, 0.5, 0.5);
        World w = c.getWorld();
        w.spawnParticle(Particle.SOUL_FIRE_FLAME, c, 40, 0.3, 0.6, 0.3, 0.05);
        w.playSound(c, Sound.BLOCK_FIRE_EXTINGUISH, 1f, 0.6f);
        w.playSound(c, Sound.PARTICLE_SOUL_ESCAPE, 2f, 0.8f);

        if (progress < needed) {
            if (thrower != null) Fx.actionBar(thrower, "<gold>The sacred fire accepts your offering <gray>(" + progress + "/" + needed + ")");
            return;
        }
        fireProgress.remove(fire);
        // the fire gives one soul, then goes out for good
        if (fire.getType() == Material.SOUL_FIRE) fire.setType(Material.AIR);
        else if (fire.getBlockData() instanceof Lightable lit) {
            lit.setLit(false);
            fire.setBlockData(lit);
        }
        Item soul = w.dropItem(c.clone().add(0, 0.6, 0), Items.create(Weapon.BLAZING_SOUL));
        soul.setInvulnerable(true);
        soul.setVelocity(new org.bukkit.util.Vector(0, 0.25, 0));
        w.spawnParticle(Particle.LAVA, c, 20, 0.3, 0.3, 0.3);
        w.playSound(c, Sound.ENTITY_BLAZE_DEATH, 1.5f, 0.6f);
        if (thrower != null) {
            Fx.actionBar(thrower, "<gold><bold>A Blazing Soul rises from the sacred fire!");
        }
    }
}
