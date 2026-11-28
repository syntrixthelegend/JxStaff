package dev.jxstaff.command;

import dev.jxstaff.JxStaff;
import dev.jxstaff.util.SchedulerUtil;
import dev.jxstaff.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public class RankCommand implements CommandExecutor, TabCompleter {

    private final JxStaff plugin;

    public RankCommand(JxStaff plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);

        if (cmd.equals("staffrank")) {
            if (args.length < 2) {
                sender.sendMessage(TextUtil.parse("&cUsage: /staffrank <player> <helper|jrmod|mod|srmod|jradmin|none>"));
                return true;
            }
            String rank = args[1].toLowerCase(Locale.ROOT);
            if (!sender.hasPermission("jxstaff.rank." + rank) && !sender.hasPermission("jxstaff.admin")) {
                sender.sendMessage(plugin.getConfigManager().getMessage("no-permission"));
                return true;
            }
            Player online = Bukkit.getPlayerExact(args[0]);
            if (online != null) {
                plugin.getRankManager().assignRank(sender, online, rank);
            } else {
                SchedulerUtil.runAsync(plugin, () -> plugin.getRankManager().assignRank(sender, Bukkit.getOfflinePlayer(args[0]), rank));
            }
            return true;
        }

        // Direct rank commands: /helper, /jrmod, /mod, /srmod, /jradmin
        if (!sender.hasPermission("jxstaff.rank." + cmd) && !sender.hasPermission("jxstaff.admin")) {
            sender.sendMessage(plugin.getConfigManager().getMessage("no-permission"));
            return true;
        }
        if (args.length < 1) {
            sender.sendMessage(TextUtil.parse("&cUsage: /" + cmd + " <player>"));
            return true;
        }
        Player online = Bukkit.getPlayerExact(args[0]);
        if (online != null) {
            plugin.getRankManager().assignRank(sender, online, cmd);
        } else {
            SchedulerUtil.runAsync(plugin, () -> plugin.getRankManager().assignRank(sender, Bukkit.getOfflinePlayer(args[0]), cmd));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        List<String> list = new ArrayList<>();
        if (args.length == 1) {
            Bukkit.getOnlinePlayers().forEach(p -> list.add(p.getName()));
        } else if (args.length == 2 && command.getName().equalsIgnoreCase("staffrank")) {
            list.addAll(plugin.getRankManager().getRankNames());
            list.add("none");
        }
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        return list.stream().filter(s -> s.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
    }
}
