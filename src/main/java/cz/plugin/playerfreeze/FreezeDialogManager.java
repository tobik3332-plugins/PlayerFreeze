package cz.plugin.playerfreeze;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

public class FreezeDialogManager {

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
            this.rawJsonTemplate = """
                    {
                      "type": "minecraft:notice",
                      "title": { "text": "Byl si Zmražen", "color": "white" },
                      "body": [
                        {
                          "type": "minecraft:plain_message",
                          "contents": { "text": "Byl si zmražen hráčem §c%freezed-by%§7.", "color": "gray" },
                          "width": 300
                        }
                      ],
                      "can_close_with_escape": false,
                      "pause": true,
                      "action": {
                        "label": { "text": "Discord Odkaz (Kopírovat)", "color": "blue" },
                        "action": {
                          "type": "minecraft:copy_to_clipboard",
                          "value": "https://discord.gg/dMv59ydPaM"
                        }
                      }
                    }
                    """;
        }
    }

    public void openFreezeDialog(Player player, String freezedBy) {
        if (player == null || !player.isOnline()) {
            return;
        }
        String resolvedJson = rawJsonTemplate.replace("%freezed-by%", freezedBy);
        try {
            JsonObject root = JsonParser.parseString(resolvedJson).getAsJsonObject();

            Component title = parseTextObject(root.getAsJsonObject("title"), Component.text("Byl si Zmražen"));
            boolean canCloseWithEscape = root.has("can_close_with_escape") && root.get("can_close_with_escape").getAsBoolean();
            boolean pause = !root.has("pause") || root.get("pause").getAsBoolean();

            List<DialogBody> bodies = new ArrayList<>();
            if (root.has("body") && root.get("body").isJsonArray()) {
                JsonArray bodyArray = root.getAsJsonArray("body");
                for (JsonElement element : bodyArray) {
                    if (!element.isJsonObject()) {
                        continue;
                    }
                    JsonObject bodyObj = element.getAsJsonObject();
                    int width = bodyObj.has("width") ? bodyObj.get("width").getAsInt() : 300;
                    Component contents = parseTextObject(bodyObj.getAsJsonObject("contents"), Component.empty());
                    bodies.add(DialogBody.plainMessage(contents, width));
                }
            }

            ActionButton actionButton = parseActionButton(root.getAsJsonObject("action"));

            Dialog dialog = Dialog.create(builder -> builder.empty()
                    .base(DialogBase.builder(title)
                            .body(bodies)
                            .canCloseWithEscape(canCloseWithEscape)
                            .pause(pause)
                            .build())
                    .type(DialogType.notice(actionButton)));

            player.showDialog(dialog);
        } catch (Exception ex) {
            plugin.getLogger().warning("Chyba při zobrazování freeze-dialog.json: " + ex.getMessage());
            player.sendMessage(MessageFormatter.parse("&cByl jsi zmražen hráčem &f" + freezedBy + "&c."));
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

    private ActionButton parseActionButton(JsonObject actionRoot) {
        String defaultLabel = "Discord Odkaz (Kopírovat)";
        String defaultValue = "https://discord.gg/dMv59ydPaM";
        Component label = Component.text(defaultLabel, NamedTextColor.BLUE);
        String clipboardValue = defaultValue;

        if (actionRoot != null) {
            if (actionRoot.has("label")) {
                label = parseTextObject(actionRoot.getAsJsonObject("label"), label);
            }
            if (actionRoot.has("action") && actionRoot.get("action").isJsonObject()) {
                JsonObject actObj = actionRoot.getAsJsonObject("action");
                if (actObj.has("value") && !actObj.get("value").isJsonNull()) {
                    clipboardValue = actObj.get("value").getAsString();
                }
            }
        }

        return ActionButton.builder(label)
                .action(DialogAction.staticAction(ClickEvent.copyToClipboard(clipboardValue)))
                .build();
    }

    private Component parseTextObject(JsonObject obj, Component fallback) {
        if (obj == null || !obj.has("text") || obj.get("text").isJsonNull()) {
            return fallback;
        }
        String rawText = obj.get("text").getAsString();
        Component comp = MessageFormatter.parse(rawText);
        if (comp.equals(Component.empty()) && rawText.contains("§")) {
            comp = LegacyComponentSerializer.legacySection().deserialize(rawText);
        }
        if (obj.has("color") && !obj.get("color").isJsonNull()) {
            NamedTextColor named = NamedTextColor.NAMES.value(obj.get("color").getAsString().toLowerCase());
            if (named != null) {
                comp = comp.colorIfAbsent(named);
            }
        }
        return comp;
    }
}
