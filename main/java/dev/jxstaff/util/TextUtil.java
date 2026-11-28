package dev.jxstaff.util;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import java.util.regex.Pattern;

public final class TextUtil {

    private static final MiniMessage MINI_MESSAGE = MiniMessage.miniMessage();
    private static final Pattern HEX_AMP = Pattern.compile("&#([A-Fa-f0-9]{6})");
    private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder()
            .character('&')
            .hexColors()
            .useUnusualXRepeatedCharacterHexFormat()
            .build();

    private TextUtil() {}

    public static Component parse(String input) {
        if (input == null || input.isEmpty()) return Component.empty();
        String norm = HEX_AMP.matcher(input).replaceAll("<#$1>");
        if (norm.contains("<") && norm.contains(">")) {
            try {
                return MINI_MESSAGE.deserialize(norm
                        .replace("&0", "<black>").replace("&1", "<dark_blue>").replace("&2", "<dark_green>")
                        .replace("&3", "<dark_aqua>").replace("&4", "<dark_red>").replace("&5", "<dark_purple>")
                        .replace("&6", "<gold>").replace("&7", "<gray>").replace("&8", "<dark_gray>")
                        .replace("&9", "<blue>").replace("&a", "<green>").replace("&b", "<aqua>")
                        .replace("&c", "<red>").replace("&d", "<light_purple>").replace("&e", "<yellow>")
                        .replace("&f", "<white>").replace("&l", "<b>").replace("&o", "<i>")
                        .replace("&n", "<u>").replace("&m", "<st>").replace("&k", "<obf>")
                        .replace("&r", "<reset>"));
            } catch (Exception ignored) {}
        }
        return LEGACY.deserialize(input);
    }

    public static String toLegacy(String input) {
        if (input == null || input.isEmpty()) return "";
        return LegacyComponentSerializer.legacySection().serialize(parse(input));
    }
}
