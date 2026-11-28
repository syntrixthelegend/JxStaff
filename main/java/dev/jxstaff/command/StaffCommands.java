package dev.jxstaff.command;

import dev.jxstaff.JxStaff;
import dev.jxstaff.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.Locale;

public class StaffCommands implements CommandExecutor {

    private final JxStaff plugin;

    public StaffCommands(JxStaff plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        switch (cmd) {
            case "jxstaff" -> {
                if (!sender.hasPermission("jxstaff.admin")) {
                    sender.sendMessage(plugin.getConfigManager().getMessage("no-permission"));
                    return true;
                }
                if (args.length > 0 && args[0].equalsIgnoreCase("reload")) {
                    plugin.getConfigManager().loadAll();
                    sender.sendMessage(plugin.getConfigManager().getMessage("reloaded"));
                } else if (args.length > 0 && args[0].equalsIgnoreCase("setupranks")) {
                    plugin.getRankManager().setupRanksInLuckPerms(sender);
                } else {
                    sender.sendMessage(TextUtil.parse("&#FF6600&lJxStaff &7v" + plugin.getDescription().getVersion() + " &fby Joban & Alex"));
                    sender.sendMessage(TextUtil.parse("&7Commands: &f/mod, /vanish, /freeze, /invsee, /ecsee, /punish, /reports, /ban, /mute, /warn, /kick, /history, /alts, /note, /staffrollback"));
                }
            }
            case "staffmode" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.staffmode")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                plugin.getStaffManager().toggleStaffMode(p);
            }
            case "vanish" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.vanish")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                plugin.getStaffManager().setVanished(p, !plugin.getStaffManager().isVanished(p.getUniqueId()));
            }
            case "freeze" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.freeze")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                if (args.length < 1) { p.sendMessage(TextUtil.parse("&cUsage: /freeze <player>")); return true; }
                Player target = Bukkit.getPlayer(args[0]);
                if (target == null) { p.sendMessage(plugin.getConfigManager().getMessage("player-not-found")); return true; }
                plugin.getStaffManager().toggleFreeze(p, target);
            }
            case "invsee" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.invsee")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                if (args.length < 1) return true;
                Player target = Bukkit.getPlayer(args[0]);
                if (target == null) { p.sendMessage(plugin.getConfigManager().getMessage("player-not-found")); return true; }
                p.openInventory(target.getInventory());
            }
            case "ecsee" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.ecsee")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                if (args.length < 1) return true;
                Player target = Bukkit.getPlayer(args[0]);
                if (target == null) { p.sendMessage(plugin.getConfigManager().getMessage("player-not-found")); return true; }
                p.openInventory(target.getEnderChest());
            }
            case "report" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.report")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                if (args.length < 2) { p.sendMessage(TextUtil.parse("&cUsage: /report <player> <reason>")); return true; }
                Player target = Bukkit.getPlayer(args[0]);
                if (target == null) { p.sendMessage(plugin.getConfigManager().getMessage("player-not-found")); return true; }
                String reason = String.join(" ", Arrays.copyOfRange(args, 1, args.length));
                plugin.getStaffManager().submitReport(p, target, reason);
            }
            case "reports" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage(plugin.getConfigManager().getMessage("player-only")); return true; }
                if (!p.hasPermission("jxstaff.reports")) { p.sendMessage(plugin.getConfigManager().getMessage("no-permission")); return true; }
                plugin.getStaffGuiManager().openReportsGui(p, 1);
            }
        }
        return true;
    }
}
