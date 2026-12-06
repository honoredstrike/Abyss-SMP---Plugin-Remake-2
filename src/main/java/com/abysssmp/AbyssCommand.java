package com.abysssmp;

import com.abysssmp.trial.TrialDefinition;
import com.abysssmp.trial.TrialStage;
import com.abysssmp.weapon.Items;
import com.abysssmp.weapon.Weapon;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class AbyssCommand implements TabExecutor {

    private final AbyssSMP plugin;

    public AbyssCommand(AbyssSMP plugin) {
        this.plugin = plugin;
    }

    private static void msg(CommandSender s, String mini) {
        s.sendMessage(Items.text(mini));
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "list" : args[0].toLowerCase(Locale.ROOT);
        boolean admin = sender.hasPermission("abysssmp.admin");

        switch (sub) {
            case "list" -> {
                msg(sender, "<dark_purple><bold>Abyss SMP Superweapons");
                for (Weapon w : Weapon.values()) {
                    if (!w.superweapon()) continue;
                    String owner = plugin.altars().claimedBy(w);
                    msg(sender, " <dark_gray>• " + w.displayName() + " <gray>(" + w.id() + ") "
                            + (owner == null ? "<green>unclaimed" : "<red>claimed by " + owner));
                }
                msg(sender, "<gray>Craft an Abyssal Altar and right-click it to start a trial.");
            }
            case "trials" -> {
                if (args.length < 2) { msg(sender, "<red>/abyss trials <weapon>"); return true; }
                Weapon w = Weapon.byId(args[1]);
                TrialDefinition d = w == null ? null : plugin.trials().definition(w);
                if (d == null) { msg(sender, "<red>No trial for that weapon."); return true; }
                msg(sender, w.displayName() + " <gray>trial (" + d.requiredPlayers() + " player"
                        + (d.requiredPlayers() == 1 ? "" : "s") + ")");
                d.offering().forEach((m, n) -> msg(sender, " <gold>Offering: <white>" + n + "x " + TrialStage.pretty(m.name())));
                int i = 1;
                for (TrialStage s : d.stages()) msg(sender, " <gray>" + i++ + ". <white>" + s.describe());
            }
            case "give" -> {
                if (!admin) { msg(sender, "<red>No permission."); return true; }
                if (args.length < 3) { msg(sender, "<red>/abyss give <player> <item>"); return true; }
                Player target = Bukkit.getPlayerExact(args[1]);
                Weapon w = Weapon.byId(args[2]);
                if (target == null || w == null) { msg(sender, "<red>Unknown player or item."); return true; }
                target.getInventory().addItem(Items.create(w))
                        .values().forEach(x -> target.getWorld().dropItemNaturally(target.getLocation(), x));
                if (w.superweapon() && plugin.altars().claimedBy(w) == null) plugin.altars().claim(w, target.getName());
                sender.sendMessage(Items.text("<green>Gave " + target.getName() + " ").append(Items.text(w.displayName())));
            }
            case "release" -> {
                if (!admin) { msg(sender, "<red>No permission."); return true; }
                Weapon w = args.length < 2 ? null : Weapon.byId(args[1]);
                if (w == null) { msg(sender, "<red>/abyss release <weapon>"); return true; }
                plugin.altars().release(w);
                msg(sender, "<green>" + w.id() + " can be earned again.");
            }
            case "stop" -> {
                if (!admin) { msg(sender, "<red>No permission."); return true; }
                msg(sender, "<green>Stopped " + plugin.trials().stopAll() + " trial(s).");
            }
            case "reload" -> {
                if (!admin) { msg(sender, "<red>No permission."); return true; }
                plugin.reloadConfig();
                plugin.trials().reload();
                plugin.altars().load();
                msg(sender, "<green>AbyssSMP reloaded.");
            }
            default -> msg(sender, "<gray>/abyss list | trials <weapon>"
                    + (admin ? " | give <player> <item> | release <weapon> | stop | reload" : ""));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> out = new ArrayList<>();
        boolean admin = sender.hasPermission("abysssmp.admin");
        if (args.length == 1) {
            out.add("list");
            out.add("trials");
            if (admin) out.addAll(List.of("give", "release", "stop", "reload"));
        } else if (args.length == 2 && args[0].equalsIgnoreCase("give") && admin) {
            for (Player p : Bukkit.getOnlinePlayers()) out.add(p.getName());
        } else if (args.length == 2 && (args[0].equalsIgnoreCase("trials") || args[0].equalsIgnoreCase("release"))) {
            for (Weapon w : Weapon.values()) if (w.superweapon()) out.add(w.id());
        } else if (args.length == 3 && args[0].equalsIgnoreCase("give") && admin) {
            for (Weapon w : Weapon.values()) out.add(w.id());
        }
        String last = args[args.length - 1].toLowerCase(Locale.ROOT);
        out.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(last));
        return out;
    }
}
