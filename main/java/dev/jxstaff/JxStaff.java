package dev.jxstaff;

import dev.jxstaff.command.PunishmentCommands;
import dev.jxstaff.command.RankCommand;
import dev.jxstaff.command.StaffCommands;
import dev.jxstaff.config.ConfigManager;
import dev.jxstaff.database.DatabaseManager;
import dev.jxstaff.discord.DiscordWebhookManager;
import dev.jxstaff.gui.StaffGuiManager;
import dev.jxstaff.manager.PunishmentManager;
import dev.jxstaff.manager.RankManager;
import dev.jxstaff.manager.StaffManager;
import org.bukkit.Bukkit;
import org.bukkit.command.PluginCommand;
import org.bukkit.plugin.java.JavaPlugin;

public class JxStaff extends JavaPlugin {

    private static JxStaff instance;

    private ConfigManager configManager;
    private DatabaseManager databaseManager;
    private DiscordWebhookManager discordWebhookManager;
    private PunishmentManager punishmentManager;
    private StaffManager staffManager;
    private StaffGuiManager staffGuiManager;
    private RankManager rankManager;

    @Override
    public void onEnable() {
        instance = this;
        long start = System.currentTimeMillis();

        this.configManager = new ConfigManager(this);
        if (!configManager.loadAll()) {
            getLogger().severe("Failed to load JxStaff configs! Disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.databaseManager = new DatabaseManager(this);
        if (!databaseManager.initialize()) {
            getLogger().severe("Failed to initialize JxStaff database! Disabling.");
            Bukkit.getPluginManager().disablePlugin(this);
            return;
        }

        this.discordWebhookManager = new DiscordWebhookManager(this);
        this.punishmentManager = new PunishmentManager(this);
        punishmentManager.initialize();

        this.staffManager = new StaffManager(this);
        staffManager.initialize();

        this.staffGuiManager = new StaffGuiManager(this);
        this.rankManager = new RankManager(this);

        RankCommand rankCmd = new RankCommand(this);
        for (String name : new String[]{"staffrank", "helper", "jrmod", "mod", "srmod", "jradmin"}) {
            PluginCommand cmd = getCommand(name);
            if (cmd != null) {
                cmd.setExecutor(rankCmd);
                cmd.setTabCompleter(rankCmd);
            }
        }

        StaffCommands staffCmds = new StaffCommands(this);
        for (String name : new String[]{"jxstaff", "staffmode", "vanish", "freeze", "invsee", "ecsee", "report", "reports"}) {
            PluginCommand cmd = getCommand(name);
            if (cmd != null) cmd.setExecutor(staffCmds);
        }

        PunishmentCommands punishCmds = new PunishmentCommands(this);
        for (String name : new String[]{"punish", "ban", "tempban", "ipban", "mute", "tempmute", "ipmute",
                "kick", "warn", "unban", "unmute", "unwarn", "history", "checkban", "checkmute", "alts", "note", "staffrollback"}) {
            PluginCommand cmd = getCommand(name);
            if (cmd != null) cmd.setExecutor(punishCmds);
        }

        getLogger().info("JxStaff v" + getDescription().getVersion() + " by Joban & Alex enabled in " + (System.currentTimeMillis() - start) + "ms!");
    }

    @Override
    public void onDisable() {
        if (databaseManager != null) {
            databaseManager.shutdown();
        }
        getLogger().info("JxStaff disabled.");
    }

    public static JxStaff getInstance() { return instance; }
    public ConfigManager getConfigManager() { return configManager; }
    public DatabaseManager getDatabaseManager() { return databaseManager; }
    public DiscordWebhookManager getDiscordWebhookManager() { return discordWebhookManager; }
    public PunishmentManager getPunishmentManager() { return punishmentManager; }
    public StaffManager getStaffManager() { return staffManager; }
    public StaffGuiManager getStaffGuiManager() { return staffGuiManager; }
    public RankManager getRankManager() { return rankManager; }
}
