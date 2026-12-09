package cz.plugin.playerfreeze;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class FreezeDialogManager {

    private static final GsonComponentSerializer GSON_COMPONENT = GsonComponentSerializer.gson();
    private static final LegacyComponentSerializer LEGACY_SECTION = LegacyComponentSerializer.legacySection();

    private final PlayerFreezePlugin plugin;
    private final File dialogFile;
    private String rawJsonTemplate;

    public FreezeDialogManager(PlayerFreezePlugin plugin) {
        this.plugin = plugin;
        this.dialogFile = new File(plugin.getDataFolder(), "freeze-dialog.json");
        reload();
    }

    public void reload() {
        if (!plugin.getDataFolder().exists()) {
            plugin.getDataFolder().mkdirs();
        }
        if (!dialogFile.exists()) {
            plugin.saveResource("freeze-dialog.json", false);
        }
        try {
            this.rawJsonTemplate = Files.readString(dialogFile.toPath(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            plugin.getLogger().severe("Nelze načíst freeze-dialog.json: " + e.getMessage());
            this.rawJsonTemplate = "{}";
        }
    }

    public void openFreezeDialog(Player player, String freezedBy) {
        if (player == null || !player.isOnline()) {
            return;
        }
        String safeBy = freezedBy == null ? "" : freezedBy;
        String resolvedJson = applyPlaceholderEverywhere(rawJsonTemplate, safeBy);

        try {
            JsonElement parsedElement = JsonParser.parseString(resolvedJson);

            // Pokud JSON odkazuje na existující registrovaný dialog (např. "minecraft:custom_options" nebo "namespace:id")
            if (parsedElement.isJsonPrimitive() && parsedElement.getAsJsonPrimitive().isString()) {
                Dialog registered = findRegisteredDialog(parsedElement.getAsString());
                if (registered != null) {
                    player.showDialog(registered);
                    return;
                }
            }

            if (!parsedElement.isJsonObject()) {
                plugin.getLogger().warning("freeze-dialog.json neobsahuje platný JSON objekt.");
                return;
            }

            JsonObject root = parsedElement.getAsJsonObject();

            // Pokud je v JSONu uveden odkaz na registrovaný dialog přes "dialog" / "id" / "key"
            String refKey = firstString(root, "dialog", "id", "key");
            if (refKey != null && !root.has("type") && !root.has("title")) {
                Dialog registered = findRegisteredDialog(refKey);
                if (registered != null) {
                    player.showDialog(registered);
                    return;
                }
            }

            Dialog dialog = buildDynamicDialogFromJson(root);
            player.showDialog(dialog);
        } catch (Exception ex) {
            plugin.getLogger().warning("Chyba při zobrazování dialogu z freeze-dialog.json: " + ex.getMessage());
        }
    }

    public void closeDialog(Player player) {
        if (player == null || !player.isOnline()) {
            return;
        }
        try {
            player.closeDialog();
        } catch (Exception ignored) {
        }
    }

    /**
     * Nahradí %freezed-by% v celém JSON textu bez ohledu na strukturu nebo typ dialogu.
     */
    private String applyPlaceholderEverywhere(String json, String freezedBy) {
        if (json == null) {
            return "{}";
        }
        return json.replace("%freezed-by%", freezedBy);
    }

    private Dialog buildDynamicDialogFromJson(JsonObject root) {
        Component title = parseComponentField(root, "title", Component.empty());
        Component externalTitle = root.has("external_title")
                ? parseComponentField(root, "external_title", title)
                : (root.has("externalTitle") ? parseComponentField(root, "externalTitle", title) : null);

        boolean canCloseWithEscape = getBoolean(root, "can_close_with_escape",
                getBoolean(root, "canCloseWithEscape", false));
        boolean pause = getBoolean(root, "pause", true);

        List<DialogBody> bodies = parseBodies(root);
        DialogType dialogType = parseDialogType(root);

        return Dialog.create(builder -> {
            var baseBuilder = DialogBase.builder(title)
                    .canCloseWithEscape(canCloseWithEscape)
                    .pause(pause);

            if (!bodies.isEmpty()) {
                baseBuilder.body(bodies);
            }
            if (externalTitle != null) {
                baseBuilder.externalTitle(externalTitle);
            }

            builder.empty()
                    .base(baseBuilder.build())
                    .type(dialogType);
        });
    }

    private List<DialogBody> parseBodies(JsonObject root) {
        List<DialogBody> bodies = new ArrayList<>();
        if (!root.has("body") || !root.get("body").isJsonArray()) {
            return bodies;
        }
        JsonArray bodyArray = root.getAsJsonArray("body");
        for (JsonElement el : bodyArray) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject bodyObj = el.getAsJsonObject();
            String bodyType = firstString(bodyObj, "type");
            if (bodyType == null || bodyType.endsWith("plain_message") || bodyObj.has("contents")) {
                int width = bodyObj.has("width") && bodyObj.get("width").isJsonPrimitive()
                        ? bodyObj.get("width").getAsInt()
                        : 300;
                Component contents = parseComponentField(bodyObj, "contents", Component.empty());
                bodies.add(DialogBody.plainMessage(contents, width));
            }
        }
        return bodies;
    }

    private DialogType parseDialogType(JsonObject root) {
        String rawType = firstString(root, "type");
        String normalizedType = rawType == null ? "notice" : rawType.toLowerCase(Locale.ROOT);
        if (normalizedType.startsWith("minecraft:")) {
            normalizedType = normalizedType.substring("minecraft:".length());
        }

        return switch (normalizedType) {
            case "confirmation" -> {
                ActionButton yesBtn = parseActionButton(getObject(root, "yes"), "Yes", "minecraft:yes");
                ActionButton noBtn = parseActionButton(getObject(root, "no"), "No", "minecraft:no");
                yield DialogType.confirmation(yesBtn, noBtn);
            }
            case "multi_action", "multi-action" -> {
                List<ActionButton> actions = parseActionList(root.get("actions"));
                int columns = getInt(root, "columns", 2);
                yield DialogType.multiAction(actions, null, columns);
            }
            case "dialog_list", "dialog-list" -> {
                RegistrySet<Dialog> dialogs = parseDialogSet(root.get("dialogs"));
                ActionButton exitAction = root.has("exit_action") && root.get("exit_action").isJsonObject()
                        ? parseActionButton(root.getAsJsonObject("exit_action"), "Back", "minecraft:back")
                        : null;
                int columns = getInt(root, "columns", 2);
                int buttonWidth = getInt(root, "button_width", 150);
                yield DialogType.dialogList(dialogs, exitAction, columns, buttonWidth);
            }
            case "server_links", "server-links" -> {
                ActionButton exitAction = root.has("exit_action") && root.get("exit_action").isJsonObject()
                        ? parseActionButton(root.getAsJsonObject("exit_action"), "Back", "minecraft:back")
                        : null;
                int columns = getInt(root, "columns", 2);
                int buttonWidth = getInt(root, "button_width", 150);
                yield DialogType.serverLinks(exitAction, columns, buttonWidth);
            }
            default -> {
                if (root.has("action") && root.get("action").isJsonObject()) {
                    ActionButton button = parseActionButton(root.getAsJsonObject("action"), "OK", "minecraft:ok");
                    yield DialogType.notice(button);
                }
                yield DialogType.notice();
            }
        };
    }

    private List<ActionButton> parseActionList(JsonElement actionsElement) {
        List<ActionButton> list = new ArrayList<>();
        if (actionsElement == null || !actionsElement.isJsonArray()) {
            return list;
        }
        for (JsonElement item : actionsElement.getAsJsonArray()) {
            if (item.isJsonObject()) {
                list.add(parseActionButton(item.getAsJsonObject(), "Action", "minecraft:action"));
            }
        }
        return list;
    }

    private RegistrySet<Dialog> parseDialogSet(JsonElement dialogsElement) {
        Registry<Dialog> dialogRegistry = RegistryAccess.registryAccess().getRegistry(RegistryKey.DIALOG);
        List<Dialog> resolved = new ArrayList<>();
        if (dialogsElement != null && dialogsElement.isJsonArray()) {
            for (JsonElement item : dialogsElement.getAsJsonArray()) {
                if (item.isJsonPrimitive() && item.getAsJsonPrimitive().isString()) {
                    Dialog d = findRegisteredDialog(item.getAsString());
                    if (d != null) {
                        resolved.add(d);
                    }
                }
            }
        }
        return RegistrySet.valueSet(RegistryKey.DIALOG, resolved);
    }

    private Dialog findRegisteredDialog(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return null;
        }
        String normalized = rawKey.trim().toLowerCase(Locale.ROOT);
        NamespacedKey namespacedKey = normalized.contains(":")
                ? NamespacedKey.fromString(normalized)
                : NamespacedKey.minecraft(normalized);
        if (namespacedKey == null) {
            return null;
        }
        Registry<Dialog> registry = RegistryAccess.registryAccess().getRegistry(RegistryKey.DIALOG);
        return registry.get(namespacedKey);
    }

    private ActionButton parseActionButton(JsonObject buttonObj, String fallbackLabel, String fallbackId) {
        Component label = Component.text(fallbackLabel);
        Component tooltip = null;
        int width = 150;
        DialogAction action = null;

        if (buttonObj != null) {
            if (buttonObj.has("label")) {
                label = parseJsonComponent(buttonObj.get("label"), label);
            }
            if (buttonObj.has("tooltip")) {
                tooltip = parseJsonComponent(buttonObj.get("tooltip"), null);
            }
            if (buttonObj.has("width") && buttonObj.get("width").isJsonPrimitive()) {
                width = buttonObj.get("width").getAsInt();
            }
            if (buttonObj.has("action") && buttonObj.get("action").isJsonObject()) {
                action = parseDialogAction(buttonObj.getAsJsonObject("action"));
            }
        }

        ActionButton.Builder builder = ActionButton.builder(label).width(width);
        if (tooltip != null) {
            builder.tooltip(tooltip);
        }
        if (action != null) {
            builder.action(action);
        }
        return builder.build();
    }

    private DialogAction parseDialogAction(JsonObject actionObj) {
        String rawActionType = firstString(actionObj, "type");
        if (rawActionType == null) {
            return null;
        }
        String type = rawActionType.toLowerCase(Locale.ROOT);
        if (type.startsWith("minecraft:")) {
            type = type.substring("minecraft:".length());
        }

        return switch (type) {
            case "copy_to_clipboard" -> {
                String value = firstString(actionObj, "value");
                yield value != null ? DialogAction.staticAction(ClickEvent.copyToClipboard(value)) : null;
            }
            case "open_url" -> {
                String url = firstString(actionObj, "url", "value");
                yield url != null ? DialogAction.staticAction(ClickEvent.openUrl(url)) : null;
            }
            case "run_command" -> {
                String cmd = firstString(actionObj, "command", "value");
                yield cmd != null ? DialogAction.staticAction(ClickEvent.runCommand(cmd)) : null;
            }
            case "suggest_command" -> {
                String cmd = firstString(actionObj, "command", "value");
                yield cmd != null ? DialogAction.staticAction(ClickEvent.suggestCommand(cmd)) : null;
            }
            case "custom" -> {
                String customId = firstString(actionObj, "id", "key");
                if (customId == null) {
                    yield null;
                }
                Key key = customId.contains(":") ? Key.key(customId) : Key.key("minecraft", customId);
                yield DialogAction.customClick(key, null);
            }
            default -> null;
        };
    }

    private Component parseComponentField(JsonObject parent, String fieldName, Component fallback) {
        if (parent == null || !parent.has(fieldName)) {
            return fallback;
        }
        return parseJsonComponent(parent.get(fieldName), fallback);
    }

    private Component parseJsonComponent(JsonElement element, Component fallback) {
        if (element == null || element.isJsonNull()) {
            return fallback;
        }

        if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
            return MessageFormatter.parse(element.getAsString());
        }

        if (element.isJsonObject()) {
            JsonObject obj = element.getAsJsonObject();
            if (obj.has("text") && obj.get("text").isJsonPrimitive()) {
                String rawText = obj.get("text").getAsString();
                Component parsed = MessageFormatter.parse(rawText);
                if (parsed.equals(Component.empty()) && rawText.contains("§")) {
                    parsed = LEGACY_SECTION.deserialize(rawText);
                }
                if (obj.has("color") && obj.get("color").isJsonPrimitive()) {
                    String colorName = obj.get("color").getAsString().toLowerCase(Locale.ROOT);
                    NamedTextColor named = NamedTextColor.NAMES.value(colorName);
                    if (named != null) {
                        parsed = parsed.colorIfAbsent(named);
                    }
                }
                return parsed;
            }

            try {
                return GSON_COMPONENT.deserializeFromTree(obj);
            } catch (Exception ignored) {
            }
        }

        try {
            return GSON_COMPONENT.deserializeFromTree(element);
        } catch (Exception ignored) {
            return fallback;
        }
    }

    private JsonObject getObject(JsonObject parent, String key) {
        if (parent != null && parent.has(key) && parent.get(key).isJsonObject()) {
            return parent.getAsJsonObject(key);
        }
        return null;
    }

    private String firstString(JsonObject obj, String... keys) {
        if (obj == null) {
            return null;
        }
        for (String key : keys) {
            if (obj.has(key) && obj.get(key).isJsonPrimitive()) {
                return obj.get(key).getAsString();
            }
        }
        return null;
    }

    private boolean getBoolean(JsonObject obj, String key, boolean fallback) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsJsonPrimitive().isBoolean()) {
            return obj.get(key).getAsBoolean();
        }
        return fallback;
    }

    private int getInt(JsonObject obj, String key, int fallback) {
        if (obj != null && obj.has(key) && obj.get(key).isJsonPrimitive() && obj.get(key).getAsJsonPrimitive().isNumber()) {
            return obj.get(key).getAsInt();
        }
        return fallback;
    }
}
