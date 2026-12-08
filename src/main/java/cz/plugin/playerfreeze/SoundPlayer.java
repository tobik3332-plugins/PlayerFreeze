package cz.plugin.playerfreeze;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.sound.Sound;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.Locale;

public class SoundPlayer {

    private final PlayerFreezePlugin plugin;

    public SoundPlayer(PlayerFreezePlugin plugin) {
        this.plugin = plugin;
    }

    public void playFreezeSound(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        boolean enabled = plugin.getConfig().getBoolean("freeze-sound.enabled", true);
        if (!enabled) {
            return;
        }

        String rawSound = plugin.getConfig().getString("freeze-sound.sound", "");
        if (rawSound == null || rawSound.isBlank()) {
            return;
        }

        float volume = (float) plugin.getConfig().getDouble("freeze-sound.volume", 1.0);
        float pitch = (float) plugin.getConfig().getDouble("freeze-sound.pitch", 1.0);
        String trimmed = rawSound.trim();

        if (trimmed.toLowerCase(Locale.ROOT).startsWith("nexo-")) {
            String songId = trimmed.substring(5).trim();
            if (songId.isEmpty()) {
                return;
            }
            if (playViaNexoApi(player, songId, volume, pitch)) {
                return;
            }
            // Fallback na custom sound key nexo:<songId> pokud Nexo API není k dispozici přes reflexi
            player.playSound(Sound.sound(Key.key("nexo", songId.toLowerCase(Locale.ROOT)), Sound.Source.MASTER, volume, pitch));
            return;
        }

        NamespacedKey key = parseNamespacedKey(trimmed);
        if (key != null && Registry.SOUNDS.get(key) != null) {
            player.playSound(Sound.sound(key, Sound.Source.MASTER, volume, pitch));
            return;
        }

        try {
            Key adventureKey = trimmed.contains(":")
                    ? Key.key(trimmed.toLowerCase(Locale.ROOT))
                    : Key.key("minecraft", trimmed.toLowerCase(Locale.ROOT).replace('.', '_'));
            player.playSound(Sound.sound(adventureKey, Sound.Source.MASTER, volume, pitch));
        } catch (Exception ex) {
            plugin.getLogger().warning("Neplatný zvuk v freeze-sound.sound: " + trimmed);
        }
    }

    private boolean playViaNexoApi(Player player, String songId, float volume, float pitch) {
        if (Bukkit.getPluginManager().getPlugin("Nexo") == null) {
            return false;
        }
        try {
            Class<?> nexoSoundsClass = Class.forName("com.nexomc.nexo.api.NexoSounds");
            Method getSoundMethod = nexoSoundsClass.getMethod("getSound", String.class);
            Object soundBuilderObj = getSoundMethod.invoke(null, songId);
            if (soundBuilderObj == null) {
                return false;
            }
            Method buildMethod = soundBuilderObj.getClass().getMethod("build");
            Object builtSound = buildMethod.invoke(soundBuilderObj);
            if (builtSound instanceof Sound adventureSound) {
                player.playSound(adventureSound);
                return true;
            }
            // Alternativně přehrání přes play(Player, float, float) nebo play(Player)
            for (Method m : soundBuilderObj.getClass().getMethods()) {
                if (m.getName().equals("play") && m.getParameterCount() == 3) {
                    m.invoke(soundBuilderObj, player, volume, pitch);
                    return true;
                }
            }
            for (Method m : soundBuilderObj.getClass().getMethods()) {
                if (m.getName().equals("play") && m.getParameterCount() == 1) {
                    m.invoke(soundBuilderObj, player);
                    return true;
                }
            }
        } catch (ReflectiveOperationException ignored) {
        }
        return false;
    }

    private NamespacedKey parseNamespacedKey(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT).replace('.', '_');
        if (lower.contains(":")) {
            String[] parts = lower.split(":", 2);
            return new NamespacedKey(parts[0], parts[1]);
        }
        return NamespacedKey.minecraft(lower);
    }
}
