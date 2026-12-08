package cz.plugin.playerfreeze;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FreezeCommands implements CommandExecutor, TabCompleter {

    private final PlayerFreezePlugin plugin;

    public FreezeCommands(PlayerFreezePlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        String senderName = sender instanceof Player p ? p.getName() : "Console";

        switch (cmd) {
            case "freeze" -> handleFreeze(sender, senderName, args);
            case "unfreeze" -> handleUnfreeze(sender, senderName, args);
            case "playerfreeze" -> handleReload(sender, senderName, args);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void handleFreeze(CommandSender sender, String senderName, String[] args) {
        if (!sender.hasPermission("playerfreeze.freeze")) {
            sender.sendMessage(plugin.getFormattedMessage("messages.no-permission", "", senderName));
            return;
        }
        if (args.length < 1) {
            sender.sendMessage(plugin.getFormattedMessage("messages.usage-freeze", "", senderName));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            target = Bukkit.getPlayer(args[0]);
        }
        if (target == null || !target.isOnline()) {
            sender.sendMessage(plugin.getFormattedMessage("messages.player-not-found", args[0], senderName));
            return;
        }
        if (sender instanceof Player senderPlayer && senderPlayer.getUniqueId().equals(target.getUniqueId())) {
            sender.sendMessage(plugin.getFormattedMessage("messages.cannot-freeze-self", target.getName(), senderName));
            return;
        }
        if (plugin.getFreezeManager().isFrozen(target.getUniqueId())) {
            sender.sendMessage(plugin.getFormattedMessage("messages.already-frozen", target.getName(), senderName));
            return;
        }

        plugin.getFreezeManager().freezePlayer(target, senderName);
        target.sendMessage(plugin.getFormattedMessage("messages.freeze-success-target", target.getName(), senderName));
        sender.sendMessage(plugin.getFormattedMessage("messages.freeze-success-sender", target.getName(), senderName));
    }

    private void handleUnfreeze(CommandSender sender, String senderName, String[] args) {
        if (!sender.hasPermission("playerfreeze.unfreeze")) {
            sender.sendMessage(plugin.getFormattedMessage("messages.no-permission", "", senderName));
            return;
        }
        if (args.length < 1) {
            sender.sendMessage(plugin.getFormattedMessage("messages.usage-unfreeze", "", senderName));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[0]);
        if (target == null) {
            target = Bukkit.getPlayer(args[0]);
        }
        if (target == null || !target.isOnline()) {
            sender.sendMessage(plugin.getFormattedMessage("messages.player-not-found", args[0], senderName));
            return;
        }
        if (!plugin.getFreezeManager().isFrozen(target.getUniqueId())) {
            sender.sendMessage(plugin.getFormattedMessage("messages.not-frozen", target.getName(), senderName));
            return;
        }

        plugin.getFreezeManager().unfreezePlayer(target.getUniqueId(), target.getName(), senderName);
        target.sendMessage(plugin.getFormattedMessage("messages.unfreeze-success-target", target.getName(), senderName));
        sender.sendMessage(plugin.getFormattedMessage("messages.unfreeze-success-sender", target.getName(), senderName));
    }

    private void handleReload(CommandSender sender, String senderName, String[] args) {
        if (!sender.hasPermission("playerfreeze.reload")) {
            sender.sendMessage(plugin.getFormattedMessage("messages.no-permission", "", senderName));
            return;
        }
        if (args.length < 1 || !args[0].equalsIgnoreCase("reload")) {
            sender.sendMessage(plugin.getFormattedMessage("messages.usage-reload", "", senderName));
            return;
        }

        plugin.reloadPluginConfigAndDialog();
        sender.sendMessage(plugin.getFormattedMessage("messages.reload-success", "", senderName));
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        List<String> completions = new ArrayList<>();

        if (cmd.equals("freeze") && sender.hasPermission("playerfreeze.freeze") && args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (sender instanceof Player sp && sp.getUniqueId().equals(online.getUniqueId())) {
                    continue;
                }
                if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    completions.add(online.getName());
                }
            }
        } else if (cmd.equals("unfreeze") && sender.hasPermission("playerfreeze.unfreeze") && args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            for (Player online : Bukkit.getOnlinePlayers()) {
                if (online.getName().toLowerCase(Locale.ROOT).startsWith(prefix)) {
                    completions.add(online.getName());
                }
            }
        } else if (cmd.equals("playerfreeze") && sender.hasPermission("playerfreeze.reload") && args.length == 1) {
            if ("reload".startsWith(args[0].toLowerCase(Locale.ROOT))) {
                completions.add("reload");
            }
        }

        return completions;
    }
}
