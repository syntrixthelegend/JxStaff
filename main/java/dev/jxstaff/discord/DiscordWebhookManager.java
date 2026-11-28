package dev.jxstaff.discord;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.jxstaff.JxStaff;
import dev.jxstaff.util.SchedulerUtil;
import org.bukkit.configuration.ConfigurationSection;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;

public class DiscordWebhookManager {

    private final JxStaff plugin;

    public DiscordWebhookManager(JxStaff plugin) {
        this.plugin = plugin;
    }

    public void send(String sectionKey, Map<String, String> placeholders) {
        var cfg = plugin.getConfigManager().getDiscord();
        String globalUrl = cfg.getString("url", "");
        ConfigurationSection sec = cfg.getConfigurationSection(sectionKey);
        if (sec == null || !sec.getBoolean("enabled", false)) return;

        String url = sec.getString("url", globalUrl);
        if (url == null || url.isBlank()) return;

        SchedulerUtil.runAsync(plugin, () -> {
            try {
                JsonObject root = new JsonObject();
                if (sec.contains("content")) {
                    root.addProperty("content", replace(sec.getString("content", ""), placeholders));
                }
                JsonObject embed = new JsonObject();
                if (sec.contains("color")) {
                    embed.addProperty("color", Integer.parseInt(sec.getString("color", "#FF3333").replace("#", ""), 16));
                }
                if (sec.contains("description")) {
                    embed.addProperty("description", replace(sec.getString("description", ""), placeholders));
                }
                if (sec.isConfigurationSection("title")) {
                    String t = replace(sec.getString("title.text", ""), placeholders);
                    if (!t.isBlank()) embed.addProperty("title", t);
                }
                if (sec.isConfigurationSection("author")) {
                    String an = replace(sec.getString("author.name", ""), placeholders);
                    if (!an.isBlank()) {
                        JsonObject author = new JsonObject();
                        author.addProperty("name", an);
                        String ai = replace(sec.getString("author.icon-url", ""), placeholders);
                        if (!ai.isBlank()) author.addProperty("icon_url", ai);
                        embed.add("author", author);
                    }
                }
                if (sec.isConfigurationSection("footer")) {
                    String ft = replace(sec.getString("footer.text", ""), placeholders);
                    if (!ft.isBlank()) {
                        JsonObject footer = new JsonObject();
                        footer.addProperty("text", ft);
                        String fi = replace(sec.getString("footer.icon", ""), placeholders);
                        if (!fi.isBlank()) footer.addProperty("icon_url", fi);
                        embed.add("footer", footer);
                    }
                }
                ConfigurationSection fieldsSec = sec.getConfigurationSection("fields");
                if (fieldsSec != null) {
                    JsonArray fields = new JsonArray();
                    for (String k : fieldsSec.getKeys(false)) {
                        ConfigurationSection f = fieldsSec.getConfigurationSection(k);
                        if (f == null) continue;
                        JsonObject field = new JsonObject();
                        field.addProperty("name", replace(f.getString("name", ""), placeholders));
                        field.addProperty("value", replace(f.getString("value", ""), placeholders));
                        field.addProperty("inline", f.getBoolean("inline", false));
                        fields.add(field);
                    }
                    embed.add("fields", fields);
                }
                JsonArray embeds = new JsonArray();
                embeds.add(embed);
                root.add("embeds", embeds);

                HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
                conn.setRequestMethod("POST");
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(root.toString().getBytes(StandardCharsets.UTF_8));
                }
                conn.getResponseCode();
                conn.disconnect();
            } catch (Exception ignored) {}
        });
    }

    private String replace(String input, Map<String, String> placeholders) {
        if (input == null) return "";
        String res = input;
        for (var e : placeholders.entrySet()) {
            res = res.replace(e.getKey(), e.getValue() == null ? "" : e.getValue());
        }
        return res;
    }
}
