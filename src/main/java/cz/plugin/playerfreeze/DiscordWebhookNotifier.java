package cz.plugin.playerfreeze;

import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public class DiscordWebhookNotifier {

    private final JavaPlugin plugin;
    private final HttpClient httpClient;

    public DiscordWebhookNotifier(JavaPlugin plugin) {
        this.plugin = plugin;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5))
                .build();
    }

    public void sendMessage(boolean enabled, String webhookUrl, String username, String rawMessage) {
        if (!enabled || webhookUrl == null || webhookUrl.isBlank()) {
            return;
        }
        String cleanText = MessageFormatter.stripFormatting(rawMessage);
        String safeUser = escapeJson(username == null || username.isBlank() ? "PlayerFreeze" : username);
        String safeContent = escapeJson(cleanText);

        String payload = "{\"username\":\"" + safeUser + "\",\"content\":\"" + safeContent + "\"}";

        plugin.getServer().getAsyncScheduler().runNow(plugin, task -> {
            try {
                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(webhookUrl.trim()))
                        .timeout(Duration.ofSeconds(10))
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                        .build();
                httpClient.send(request, HttpResponse.BodyHandlers.discarding());
            } catch (Exception ex) {
                plugin.getLogger().warning("Nepodařilo se odeslat Discord webhook: " + ex.getMessage());
            }
        });
    }

    private String escapeJson(String value) {
        StringBuilder out = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> out.append("\\\\");
                case '"' -> out.append("\\\"");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> out.append(c);
            }
        }
        return out.toString();
    }
}
