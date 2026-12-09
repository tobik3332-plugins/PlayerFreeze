package cz.plugin.playerfreeze;

import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class FreezeManager {

    private final PlayerFreezePlugin plugin;
    private final File frozenDataFile;
    private final Map<UUID, String> frozenPlayers = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> previousAllowFlight = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastDialogOpenMillis = new ConcurrentHashMap<>();
    private final Set<UUID> needsDialogReopen = ConcurrentHashMap.newKeySet();
    private final Set<UUID> notifiedDialogClose = ConcurrentHashMap.newKeySet();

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
        UUID uuid = target.getUniqueId();
        frozenPlayers.put(uuid, frozenBy);
        previousAllowFlight.put(uuid, target.getAllowFlight());
        target.setFlying(false);
        target.setAllowFlight(true);
        needsDialogReopen.remove(uuid);
        notifiedDialogClose.remove(uuid);
        saveFrozenData();

        plugin.getSoundPlayer().playFreezeSound(target);
        target.sendMessage(plugin.getFormattedMessage("messages.target.on-freeze", target.getName(), frozenBy));
        openAndTrackDialog(target, frozenBy, false);
        plugin.notifyEvent("freeze", target.getName(), frozenBy);
    }

    public void unfreezePlayer(UUID targetId, String targetName, String unfrozenBy) {
        String frozenBy = getFrozenBy(targetId);
        frozenPlayers.remove(targetId);
        Boolean prevFlight = previousAllowFlight.remove(targetId);
        lastDialogOpenMillis.remove(targetId);
        needsDialogReopen.remove(targetId);
        notifiedDialogClose.remove(targetId);
        saveFrozenData();

        Player target = Bukkit.getPlayer(targetId);
        if (target != null && target.isOnline()) {
            target.setFlying(false);
            target.setAllowFlight(prevFlight != null && prevFlight);
            plugin.getDialogManager().closeDialog(target);
            plugin.getSoundPlayer().playUnfreezeSound(target);
            target.sendMessage(plugin.getFormattedMessage("messages.target.on-unfreeze", targetName, unfrozenBy));
        }

        plugin.notifyEvent("unfreeze", targetName, frozenBy.isEmpty() ? unfrozenBy : unfrozenBy);
    }

    public void markDialogClosedByPlayer(UUID playerId) {
        if (isFrozen(playerId)) {
            needsDialogReopen.add(playerId);
        }
    }

    private void openAndTrackDialog(Player player, String frozenBy, boolean sendReopenMessage) {
        UUID uuid = player.getUniqueId();
        lastDialogOpenMillis.put(uuid, System.currentTimeMillis());
        if (sendReopenMessage && notifiedDialogClose.add(uuid)) {
            player.sendMessage(plugin.getFormattedMessage("messages.target.on-dialog-reopen", player.getName(), frozenBy));
        }
        plugin.getDialogManager().openFreezeDialog(player, frozenBy);
    }

    public void handleQuit(Player player) {
        UUID uuid = player.getUniqueId();
        lastDialogOpenMillis.remove(uuid);
        needsDialogReopen.remove(uuid);
        notifiedDialogClose.remove(uuid);
        if (isFrozen(uuid)) {
            String frozenBy = getFrozenBy(uuid);
            plugin.notifyEvent("quit", player.getName(), frozenBy);
        }
    }

    public void handleJoin(Player player) {
        UUID uuid = player.getUniqueId();
        if (isFrozen(uuid)) {
            String frozenBy = getFrozenBy(uuid);
            previousAllowFlight.putIfAbsent(uuid, player.getAllowFlight());
            player.setFlying(false);
            player.setAllowFlight(true);
            needsDialogReopen.remove(uuid);
            notifiedDialogClose.remove(uuid);
            plugin.notifyEvent("join", player.getName(), frozenBy);
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (player.isOnline() && isFrozen(uuid)) {
                    player.sendMessage(plugin.getFormattedMessage("messages.target.on-join-while-frozen", player.getName(), frozenBy));
                    openAndTrackDialog(player, frozenBy, false);
                }
            }, 5L);
        }
    }

    public void reopenDialogsForAllFrozen() {
        boolean forceReopen = plugin.getConfig().getBoolean("reopen-even-if-not-closed", false);
        long cooldownMillis = Math.max(1L, plugin.getConfig().getLong("dialog-reopen-cooldown-seconds", 15L)) * 1000L;
        long now = System.currentTimeMillis();

        for (Map.Entry<UUID, String> entry : frozenPlayers.entrySet()) {
            UUID uuid = entry.getKey();
            String frozenBy = entry.getValue();
            Player player = Bukkit.getPlayer(uuid);
            if (player != null && player.isOnline()) {
                player.setFlying(false);
                player.setAllowFlight(true);

                boolean closedByEvent = needsDialogReopen.remove(uuid);
                long lastOpen = lastDialogOpenMillis.getOrDefault(uuid, 0L);
                boolean cooldownElapsed = (now - lastOpen) >= cooldownMillis;

                if (forceReopen || closedByEvent || cooldownElapsed) {
                    openAndTrackDialog(player, frozenBy, closedByEvent);
                }
            }
        }
    }

    public void loadFrozenData() {
        frozenPlayers.clear();
        lastDialogOpenMillis.clear();
        needsDialogReopen.clear();
        notifiedDialogClose.clear();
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
