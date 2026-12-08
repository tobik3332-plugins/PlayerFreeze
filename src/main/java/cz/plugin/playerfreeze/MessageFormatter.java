package cz.plugin.playerfreeze;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MessageFormatter {

    private static final Pattern AMPERSAND_HEX_PATTERN = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final Pattern ANGLE_HEX_PATTERN = Pattern.compile("<#([A-Fa-f0-9]{6})>");
    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer SECTION_SERIALIZER = LegacyComponentSerializer.legacySection();

    private MessageFormatter() {
    }

    public static Component parse(String raw) {
        if (raw == null || raw.isEmpty()) {
            return Component.empty();
        }
        String normalized = normalizeColors(raw);
        if (containsMiniMessageTags(normalized)) {
            return MINI_MESSAGE.deserialize(normalized);
        }
        return SECTION_SERIALIZER.deserialize(normalized);
    }

    public static String stripFormatting(String raw) {
        if (raw == null) {
            return "";
        }
        String plain = SECTION_SERIALIZER.serialize(parse(raw));
        return plain.replaceAll("§[0-9A-FK-ORa-fk-or]", "");
    }

    private static String normalizeColors(String input) {
        String result = input;

        Matcher ampHex = AMPERSAND_HEX_PATTERN.matcher(result);
        StringBuffer sb1 = new StringBuffer();
        while (ampHex.find()) {
            ampHex.appendReplacement(sb1, "<#" + ampHex.group(1) + ">");
        }
        ampHex.appendTail(sb1);
        result = sb1.toString();

        Matcher angleHex = ANGLE_HEX_PATTERN.matcher(result);
        StringBuffer sb2 = new StringBuffer();
        while (angleHex.find()) {
            String hex = angleHex.group(1);
            StringBuilder legacyHex = new StringBuilder("§x");
            for (char c : hex.toCharArray()) {
                legacyHex.append('§').append(c);
            }
            angleHex.appendReplacement(sb2, legacyHex.toString());
        }
        angleHex.appendTail(sb2);
        result = sb2.toString();

        return result.replace('&', '§');
    }

    private static boolean containsMiniMessageTags(String text) {
        return text.contains("<") && text.contains(">");
    }
}
