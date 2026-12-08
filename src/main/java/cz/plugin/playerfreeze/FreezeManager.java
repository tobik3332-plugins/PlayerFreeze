package cz.plugin.playerfreeze;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class FreezeManager {

    private final PlayerFreezePlugin plugin;
    private final File frozenDataFile;
    private final Map<UUID, String> frozenPlayers = new ConcurrentHashMap<>();

    public FreezeManager(PlayerFreezePlugin plugin) {
        this.plugin = plugin;
        this.frozenDataFile = new File(plugin.getDataFolder(), "frozen-players.yml");
        loadFrozenData();
    }

    public boolean isFrozen(UUID playerId) {
        return frozenPlayers.containsKey(playerId);
    }

    public String getFrozenBy(UUID playerId) {
        return frozenPlayers.getOrDefault(playerId, "Server");
    }

    public void freezePlayer(Player target, String frozenBy) {
        frozenPlayers.put(target.getUniqueId(), frozenBy);
        saveFrozenData();
        plugin.getSoundPlayer().playFreezeSound(target);
        target.sendMessage(plugin.getFormattedMessage("messages.target.on-freeze", target.getName(), frozenBy));
        plugin.getDialogManager().openFreezeDialog(target, frozenBy);
        plugin.notifyEvent("freeze", target.getName(), frozenBy);
    }

    public void unfreezePlayer(UUID targetId, String targetName, String unfrozenBy) {
        String frozenBy = getFrozenBy(targetId);
        frozenPlayers.remove(targetId);
        saveFrozenData();

        Player target = Bukkit.getPlayer(targetId);
        if (target != null && target.isOnline()) {
            plugin.getDialogManager().closeDialog(target);
            plugin.getSoundPlayer().playUnfreezeSound(target);
            target.sendMessage(plugin.getFormattedMessage("messages.target.on-unfreeze", targetName, unfrozenBy));
        }

        plugin.notifyEvent("unfreeze", targetName, frozenBy.isEmpty() ? unfrozenBy : unfrozenBy);
    }

    public void handleQuit(Player player) {
        UUID uuid = player.getUniqueId();
        if (isFrozen(uuid)) {
            String frozenBy = getFrozenBy(uuid);
            plugin.notifyEvent("quit", player.getName(), frozenBy);
        }
    }

    public void handleJoin(Player player) {
        UUID uuid = player.getUniqueId();
        if (isFrozen(uuid)) {
            String frozenBy = getFrozenBy(uuid);
            plugin.notifyEvent("join", player.getName(), frozenBy);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && isFrozen(uuid)) {
                    player.sendMessage(plugin.getFormattedMessage("messages.target.on-join-while-frozen", player.getName(), frozenBy));
                    plugin.getDialogManager().openFreezeDialog(player, frozenBy);
                }
            }, 5L);
        }
    }

    public void reopenDialogsForAllFrozen() {
        for (Map.Entry<UUID, String> entry : frozenPlayers.entrySet()) {
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player != null && player.isOnline()) {
                player.sendMessage(plugin.getFormattedMessage("messages.target.on-dialog-reopen", player.getName(), entry.getValue()));
                plugin.getDialogManager().openFreezeDialog(player, entry.getValue());
            }
        }
    }

    public void loadFrozenData() {
        frozenPlayers.clear();
        if (!frozenDataFile.exists()) {
            return;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(frozenDataFile);
        ConfigurationSection section = yaml.getConfigurationSection("frozen");
        if (section == null) {
            return;
        }
        for (String key : section.getKeys(false)) {
            try {
                UUID uuid = UUID.fromString(key);
                String by = section.getString(key, "Server");
                frozenPlayers.put(uuid, by);
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    public void saveFrozenData() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        for (Map.Entry<UUID, String> entry : frozenPlayers.entrySet()) {
            yaml.set("frozen." + entry.getKey(), entry.getValue());
        }
        try {
            yaml.save(frozenDataFile);
        } catch (IOException e) {
            plugin.getLogger().severe("Nelze uložit frozen-players.yml: " + e.getMessage());
        }
    }
}
