package com.abysssmp;

import com.abysssmp.trial.AltarManager;
import com.abysssmp.trial.RedlineUpgrade;
import com.abysssmp.trial.RitualTask;
import com.abysssmp.trial.TrialManager;
import com.abysssmp.util.Fx;
import com.abysssmp.weapon.Abilities;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import com.abysssmp.weapon.WeaponListener;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.PluginCommand;
import org.bukkit.inventory.ShapedRecipe;
import org.bukkit.plugin.java.JavaPlugin;

public final class AbyssSMP extends JavaPlugin {

    private static AbyssSMP instance;

    private Abilities abilities;
    private AltarManager altars;
    private TrialManager trials;

    public static AbyssSMP get() { return instance; }

    @Override
    public void onEnable() {
        instance = this;
        saveDefaultConfig();
        Items.init(this);

        abilities = new Abilities(this);
        altars = new AltarManager(this);
        trials = new TrialManager(this);

        var pm = getServer().getPluginManager();
        pm.registerEvents(new WeaponListener(this, abilities), this);
        pm.registerEvents(altars, this);
        pm.registerEvents(trials, this);
        RedlineUpgrade redlineUpgrade = new RedlineUpgrade(this);
        pm.registerEvents(redlineUpgrade, this);
        redlineUpgrade.registerRecipe();
        Bukkit.getScheduler().runTaskTimer(this, redlineUpgrade, 20L, 5L);

        register("abyss", new AbyssCommand(this));
        register("qenchant", new QEnchantCommand(this));

        addRecipes();

        Bukkit.getScheduler().runTaskTimer(this, abilities::scarletTick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, abilities::wingsTick, 20L, 20L);
        Bukkit.getScheduler().runTaskTimer(this, new RitualTask(this), 20L, 10L);

        getLogger().info("AbyssSMP enabled – " + Weapon.values().length + " items, trials loaded.");
    }

    @Override
    public void onDisable() {
        if (trials != null) trials.stopAll();
        if (abilities != null) abilities.shutdown();
        if (altars != null) altars.save();
        Fx.clearAll();
    }

    private void register(String name, org.bukkit.command.TabExecutor exec) {
        PluginCommand cmd = getCommand(name);
        if (cmd == null) return;
        cmd.setExecutor(exec);
        cmd.setTabCompleter(exec);
    }

    private void addRecipes() {
        if (getConfig().getBoolean("player-soul-recipe", true)) {
            NamespacedKey key = new NamespacedKey(this, "player_soul");
            Bukkit.removeRecipe(key);
            ShapedRecipe soul = new ShapedRecipe(key, Items.create(Weapon.PLAYER_SOUL));
            soul.shape("EEE", "EGE", "EEE");
            soul.setIngredient('E', Material.ECHO_SHARD);
            soul.setIngredient('G', Material.ENCHANTED_GOLDEN_APPLE);
            Bukkit.addRecipe(soul);
        }
        if (getConfig().getBoolean("altar-recipe", true)) {
            NamespacedKey key = new NamespacedKey(this, "abyssal_altar");
            Bukkit.removeRecipe(key);
            ShapedRecipe altar = new ShapedRecipe(key, Items.create(Weapon.ALTAR));
            altar.shape("CEC", "ELE", "CEC");
            altar.setIngredient('C', Material.CRYING_OBSIDIAN);
            altar.setIngredient('E', Material.ECHO_SHARD);
            altar.setIngredient('L', Material.LODESTONE);
            Bukkit.addRecipe(altar);
        }
    }

    public Abilities abilities() { return abilities; }
    public AltarManager altars() { return altars; }
    public TrialManager trials() { return trials; }
}
