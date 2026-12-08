package cz.plugin.playerfreeze;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public class PlayerFreezePlugin extends JavaPlugin {

    private FreezeManager freezeManager;
    private FreezeDialogManager dialogManager;
    private DiscordWebhookNotifier webhookNotifier;
    private SoundPlayer soundPlayer;
    private BukkitTask dialogWatchdogTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();

        this.dialogManager = new FreezeDialogManager(this);
        this.freezeManager = new FreezeManager(this);
        this.webhookNotifier = new DiscordWebhookNotifier(this);
        this.soundPlayer = new SoundPlayer(this);

        FreezeCommands commands = new FreezeCommands(this);
        registerCommand("freeze", commands);
        registerCommand("unfreeze", commands);
        registerCommand("playerfreeze", commands);

        Bukkit.getPluginManager().registerEvents(new FreezeProtectionListener(this), this);

        startDialogWatchdog();
        getLogger().info("PlayerFreeze úspěšně zapnut.");
    }

    @Override
    public void onDisable() {
        if (dialogWatchdogTask != null) {
            dialogWatchdogTask.cancel();
            dialogWatchdogTask = null;
        }
        if (freezeManager != null) {
            freezeManager.saveFrozenData();
        }
        getLogger().info("PlayerFreeze vypnut.");
    }

    public void reloadPluginConfigAndDialog() {
        reloadConfig();
        dialogManager.reload();
        startDialogWatchdog();
    }

    private void startDialogWatchdog() {
        if (dialogWatchdogTask != null) {
            dialogWatchdogTask.cancel();
        }
        long interval = Math.max(5L, getConfig().getLong("dialog-reopen-interval-ticks", 10L));
        dialogWatchdogTask = Bukkit.getScheduler().runTaskTimer(this, () -> {
            if (freezeManager != null) {
                freezeManager.reopenDialogsForAllFrozen();
            }
        }, interval, interval);
    }

    private void registerCommand(String name, FreezeCommands executor) {
        PluginCommand command = getCommand(name);
        if (command != null) {
            command.setExecutor(executor);
            command.setTabCompleter(executor);
        }
    }

    public Component getFormattedMessage(String path, String playerName, String byName) {
        String raw = getConfig().getString(path, "");
        String replaced = raw
                .replace("%player%", playerName)
                .replace("%by%", byName)
                .replace("%freezed-by%", byName);
        return MessageFormatter.parse(replaced);
    }

    public void notifyEvent(String eventKey, String playerName, String byName) {
        String chatRaw = getConfig().getString("messages.notify." + eventKey, "")
                .replace("%player%", playerName)
                .replace("%by%", byName);
        Component chatComponent = MessageFormatter.parse(chatRaw);

        for (Player online : Bukkit.getOnlinePlayers()) {
            if (online.hasPermission("playerfreeze.notifi")) {
                online.sendMessage(chatComponent);
            }
        }
        Bukkit.getConsoleSender().sendMessage(chatComponent);

        boolean webhookEnabled = getConfig().getBoolean("discord-webhook.enabled", false);
        String webhookUrl = getConfig().getString("discord-webhook.url", "");
        String webhookUsername = getConfig().getString("discord-webhook.username", "PlayerFreeze");
        String discordRaw = getConfig().getString("discord-webhook.messages." + eventKey, "")
                .replace("%player%", playerName)
                .replace("%by%", byName);

        webhookNotifier.sendMessage(webhookEnabled, webhookUrl, webhookUsername, discordRaw);
    }

    public FreezeManager getFreezeManager() {
        return freezeManager;
    }

    public FreezeDialogManager getDialogManager() {
        return dialogManager;
    }

    public SoundPlayer getSoundPlayer() {
        return soundPlayer;
    }
}
