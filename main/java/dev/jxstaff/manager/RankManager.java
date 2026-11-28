package dev.jxstaff.manager;

import dev.jxstaff.JxStaff;
import dev.jxstaff.util.SchedulerUtil;
import dev.jxstaff.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.util.*;

public class RankManager {

    private final JxStaff plugin;

    public RankManager(JxStaff plugin) {
        this.plugin = plugin;
    }

    public Set<String> getRankNames() {
        ConfigurationSection sec = plugin.getConfigManager().getRanks().getConfigurationSection("ranks");
        return sec != null ? sec.getKeys(false) : Set.of();
    }

    public void assignRank(CommandSender actor, OfflinePlayer target, String rankId) {
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            actor.sendMessage(TextUtil.parse("&#FF3333LuckPerms must be installed to assign staff ranks!"));
            return;
        }

        String targetName = target.getName() != null ? target.getName() : target.getUniqueId().toString();
        ConfigurationSection ranksSec = plugin.getConfigManager().getRanks().getConfigurationSection("ranks");
        if (ranksSec == null) return;

        boolean removing = rankId.equalsIgnoreCase("none") || rankId.equalsIgnoreCase("remove");
        ConfigurationSection targetRank = removing ? null : ranksSec.getConfigurationSection(rankId.toLowerCase(Locale.ROOT));
        if (!removing && targetRank == null) {
            actor.sendMessage(TextUtil.parse("&#FF3333Unknown staff rank: &f" + rankId));
            return;
        }

        SchedulerUtil.runSync(plugin, () -> {
            // Remove any existing staff-track groups cleanly
            for (String key : ranksSec.getKeys(false)) {
                String lpGroup = ranksSec.getString(key + ".luckperms-group", key);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + targetName + " parent remove " + lpGroup);
            }

            if (removing) {
                actor.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                        + plugin.getConfigManager().getRawLang("rank-removed", "Removed staff rank from %player%.")
                        .replace("%player%", targetName)));
                plugin.getDiscordWebhookManager().send("rank-change", Map.of(
                        "%player%", targetName, "%staff%", actor.getName(), "%rank%", "None (Removed)"
                ));
                return;
            }

            String newGroup = targetRank.getString("luckperms-group", rankId.toLowerCase(Locale.ROOT));
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp user " + targetName + " parent add " + newGroup);

            actor.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + plugin.getConfigManager().getRawLang("rank-assigned", "Assigned %rank% to %player%.")
                    .replace("%player%", targetName)
                    .replace("%rank%", rankId.toLowerCase(Locale.ROOT))));

            if (target.isOnline() && target.getPlayer() != null) {
                Player online = target.getPlayer();
                SchedulerUtil.runEntity(plugin, online, () -> online.sendMessage(TextUtil.parse(
                        plugin.getConfigManager().getConfig().getString("prefix", "")
                                + plugin.getConfigManager().getRawLang("rank-received", "You were promoted to %rank% by %staff%!")
                                .replace("%rank%", rankId.toLowerCase(Locale.ROOT))
                                .replace("%staff%", actor.getName()))));
            }

            plugin.getDiscordWebhookManager().send("rank-change", Map.of(
                    "%player%", targetName, "%staff%", actor.getName(), "%rank%", rankId.toLowerCase(Locale.ROOT)
            ));
        });
    }

    public void setupRanksInLuckPerms(CommandSender actor) {
        if (!Bukkit.getPluginManager().isPluginEnabled("LuckPerms")) {
            actor.sendMessage(TextUtil.parse("&#FF3333LuckPerms must be installed to run setup!"));
            return;
        }
        ConfigurationSection ranksSec = plugin.getConfigManager().getRanks().getConfigurationSection("ranks");
        if (ranksSec == null) return;

        SchedulerUtil.runSync(plugin, () -> {
            int count = 0;
            for (String key : ranksSec.getKeys(false)) {
                ConfigurationSection sec = ranksSec.getConfigurationSection(key);
                if (sec == null) continue;
                String group = sec.getString("luckperms-group", key);
                int weight = sec.getInt("weight", 10);
                String prefix = sec.getString("prefix", "");

                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp creategroup " + group);
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp group " + group + " setweight " + weight);
                if (!prefix.isBlank()) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp group " + group + " meta setprefix " + weight + " \"" + prefix + "\"");
                }
                for (String perm : sec.getStringList("permissions")) {
                    Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "lp group " + group + " permission set " + perm + " true");
                }
                count++;
            }
            actor.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + "&#33FF33Configured &f" + count + " &#33FF33staff groups, prefixes, and permissions in LuckPerms!"));
        });
    }
}
