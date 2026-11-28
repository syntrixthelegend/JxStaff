package dev.jxstaff.config;

import dev.jxstaff.JxStaff;
import dev.jxstaff.util.TextUtil;
import net.kyori.adventure.text.Component;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

public class ConfigManager {

    private final JxStaff plugin;
    private FileConfiguration config;
    private FileConfiguration punishments;
    private FileConfiguration staffmode;
    private FileConfiguration discord;
    private FileConfiguration lang;
    private FileConfiguration ranks;
    private final Map<String, FileConfiguration> guiConfigs = new HashMap<>();

    public ConfigManager(JxStaff plugin) {
        this.plugin = plugin;
    }

    public boolean loadAll() {
        try {
            this.config = loadYaml("config.yml");
            this.punishments = loadYaml("punishments.yml");
            this.staffmode = loadYaml("staffmode.yml");
            this.discord = loadYaml("discord.yml");
            this.lang = loadYaml("lang.yml");
            this.ranks = loadYaml("ranks.yml");

            String[] guis = {"punish-gui.yml", "history-gui.yml", "reports-gui.yml", "alts-gui.yml"};
            guiConfigs.clear();
            for (String g : guis) {
                guiConfigs.put(g.replace("-gui.yml", ""), loadYaml("guis/" + g));
            }
            return true;
        } catch (Exception e) {
            plugin.getLogger().severe("Failed to load JxStaff configs: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private FileConfiguration loadYaml(String path) {
        File file = new File(plugin.getDataFolder(), path);
        if (!file.exists()) {
            file.getParentFile().mkdirs();
            plugin.saveResource(path, false);
        }
        return YamlConfiguration.loadConfiguration(file);
    }

    public Component getMessage(String path) {
        String prefix = config.getString("prefix", "");
        String raw = lang.getString(path, path);
        return TextUtil.parse(prefix + raw);
    }

    public String getRawLang(String path, String def) {
        return lang.getString(path, def);
    }

    public FileConfiguration getConfig() { return config; }
    public FileConfiguration getPunishments() { return punishments; }
    public FileConfiguration getStaffmode() { return staffmode; }
    public FileConfiguration getDiscord() { return discord; }
    public FileConfiguration getLang() { return lang; }
    public FileConfiguration getRanks() { return ranks; }
    public FileConfiguration getGui(String name) { return guiConfigs.get(name); }
}
