package dev.jxstaff.command;

import dev.jxstaff.JxStaff;
import dev.jxstaff.model.Punishment;
import dev.jxstaff.util.DurationUtil;
import dev.jxstaff.util.SchedulerUtil;
import dev.jxstaff.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Pattern;

public class PunishmentCommands implements CommandExecutor {

    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3}\\.){3}\\d{1,3}$");

    private static boolean isIpAddress(String input) {
        return IPV4.matcher(input).matches() || input.contains(":");
    }

    private void resolveOffline(String name, Consumer<OfflinePlayer> cb) {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) { cb.accept(online); return; }
        SchedulerUtil.runAsync(plugin, () -> cb.accept(Bukkit.getOfflinePlayer(name)));
    }

    private final JxStaff plugin;

    public PunishmentCommands(JxStaff plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String cmd = command.getName().toLowerCase(Locale.ROOT);
        if (!sender.hasPermission("jxstaff." + cmd)) {
            sender.sendMessage(plugin.getConfigManager().getMessage("no-permission"));
            return true;
        }

        if (cmd.equals("punish")) {
            if (!(sender instanceof Player staff) || args.length < 1) return true;
            plugin.getStaffGuiManager().openPunishGui(staff, args[0]);
            return true;
        }

        if (cmd.equals("history")) {
            if (!(sender instanceof Player staff) || args.length < 1) return true;
            resolveOffline(args[0], target -> plugin.getStaffGuiManager().openHistoryGui(staff, target.getUniqueId(), args[0], 1));
            return true;
        }

        if (cmd.equals("alts")) {
            if (!(sender instanceof Player staff) || args.length < 1) return true;
            resolveOffline(args[0], target -> plugin.getStaffGuiManager().openAltsGui(staff, target.getUniqueId(), args[0]));
            return true;
        }

        if (cmd.equals("checkban") || cmd.equals("checkmute")) {
            if (args.length < 1) return true;
            resolveOffline(args[0], target -> {
                long now = System.currentTimeMillis();
                Punishment active = cmd.equals("checkban")
                        ? plugin.getPunishmentManager().getActiveBan(target.getUniqueId(), null, now)
                        : plugin.getPunishmentManager().getActiveMute(target.getUniqueId(), null, now);
                if (active == null) {
                    sender.sendMessage(TextUtil.parse("&a" + args[0] + " has no active " + (cmd.equals("checkban") ? "ban." : "mute.")));
                } else {
                    String dur = active.isPermanent() ? "Permanent" : DurationUtil.formatRemaining(active.getExpiresAt() - now, "Permanent");
                    sender.sendMessage(TextUtil.parse("&c" + args[0] + " is punished by &f" + active.getActorName() + " &7(" + dur + ") &c- &f" + active.getReason()));
                }
            });
            return true;
        }

        if (cmd.equals("staffrollback")) {
            if (args.length < 2) {
                sender.sendMessage(TextUtil.parse("&cUsage: /staffrollback <staff> <duration>"));
                return true;
            }
            long ms = DurationUtil.parseMillis(args[1]);
            if (ms <= 0) {
                sender.sendMessage(TextUtil.parse("&cInvalid duration: " + args[1]));
                return true;
            }
            long since = System.currentTimeMillis() - ms;
            SchedulerUtil.runAsync(plugin, () -> {
                int count = plugin.getDatabaseManager().rollbackByStaff(args[0], since);
                plugin.getPunishmentManager().reloadActivePunishments();
                sender.sendMessage(TextUtil.parse("&aRolled back &f" + count + " &aactive punishments issued by &f" + args[0] + "&a."));
            });
            return true;
        }

        if (cmd.equals("note")) {
            if (args.length < 2) {
                sender.sendMessage(TextUtil.parse("&cUsage: /note <player> <add|list|remove> [text|id]"));
                return true;
            }
            OfflinePlayer target = Bukkit.getOfflinePlayer(args[0]);
            switch (args[1].toLowerCase(Locale.ROOT)) {
                case "add" -> {
                    if (args.length < 3) return true;
                    String text = String.join(" ", Arrays.copyOfRange(args, 2, args.length));
                    plugin.getDatabaseManager().insertNote(target.getUniqueId(), args[0], sender.getName(), text);
                    sender.sendMessage(TextUtil.parse("&aNote added for &f" + args[0] + "&a."));
                }
                case "list" -> plugin.getDatabaseManager().loadNotes(target.getUniqueId()).thenAccept(notes -> {
                    sender.sendMessage(TextUtil.parse("&#00DDFFNotes for &f" + args[0] + "&7 (" + notes.size() + "):"));
                    for (var n : notes) {
                        sender.sendMessage(TextUtil.parse(" &7#" + n.id() + " &f" + n.authorName() + "&7: &f" + n.note()));
                    }
                });
                case "remove" -> {
                    if (args.length < 3) return true;
                    try {
                        plugin.getDatabaseManager().deleteNote(Integer.parseInt(args[2]));
                        sender.sendMessage(TextUtil.parse("&aRemoved note #" + args[2]));
                    } catch (NumberFormatException ignored) {}
                }
            }
            return true;
        }

        // Parse optional -s flag
        List<String> argList = new ArrayList<>(Arrays.asList(args));
        boolean silent = argList.remove("-s") || argList.remove("-S");
        if (argList.isEmpty()) {
            sender.sendMessage(TextUtil.parse("&cUsage: /" + cmd + " [-s] <player> [duration] [reason]"));
            return true;
        }

        String targetInput = argList.get(0);
        if (cmd.equals("unban") || cmd.equals("unmute")) {
            boolean isIp = isIpAddress(targetInput);
            OfflinePlayer target = isIp ? null : Bukkit.getOfflinePlayer(targetInput);
            boolean ok = cmd.equals("unban")
                    ? plugin.getPunishmentManager().revokeByTarget(sender, target, isIp ? targetInput : null, Punishment.Type.BAN, Punishment.Type.IPBAN)
                    : plugin.getPunishmentManager().revokeByTarget(sender, target, isIp ? targetInput : null, Punishment.Type.MUTE, Punishment.Type.IPMUTE);
            if (ok) {
                String reason = argList.size() > 1 ? String.join(" ", argList.subList(1, argList.size())) : "Unpunished";
                String bcKey = cmd.equals("unban") ? "broadcast.unban" : "broadcast.unmute";
                var bc = TextUtil.parse((silent ? plugin.getConfigManager().getRawLang("broadcast.silent-prefix", "[Silent] ") : "")
                        + plugin.getConfigManager().getRawLang(bcKey, "%player% unpunished by %staff%")
                        .replace("%player%", targetInput).replace("%staff%", sender.getName()).replace("%reason%", reason));
                Bukkit.broadcast(bc);
                plugin.getDiscordWebhookManager().send(cmd, Map.of("%player%", targetInput, "%staff%", sender.getName(), "%reason%", reason));
            } else {
                sender.sendMessage(TextUtil.parse("&cNo active punishment found for " + targetInput));
            }
            return true;
        }

        if (cmd.equals("unwarn")) {
            try {
                int id = Integer.parseInt(targetInput);
                plugin.getPunishmentManager().revokeById(id, sender.getName(), "Unwarned");
                sender.sendMessage(TextUtil.parse("&aRemoved warning #" + id));
            } catch (NumberFormatException e) {
                OfflinePlayer target = Bukkit.getOfflinePlayer(targetInput);
                plugin.getPunishmentManager().revokeByTarget(sender, target, null, Punishment.Type.WARN);
                sender.sendMessage(TextUtil.parse("&aCleared active warnings for &f" + targetInput));
            }
            return true;
        }

        // Issue punishments: ban, tempban, ipban, mute, tempmute, ipmute, kick, warn
        long durationMs = 0L;
        int reasonStartIdx = 1;
        if (argList.size() >= 2 && !cmd.equals("kick") && !cmd.equals("warn")) {
            long parsed = DurationUtil.parseMillis(argList.get(1));
            if (parsed > 0) {
                durationMs = parsed;
                reasonStartIdx = 2;
            } else if (cmd.equals("tempban") || cmd.equals("tempmute")) {
                sender.sendMessage(TextUtil.parse("&cInvalid duration: " + argList.get(1)));
                return true;
            }
        }

        Punishment.Type type = switch (cmd) {
            case "ban", "tempban" -> Punishment.Type.BAN;
            case "ipban" -> Punishment.Type.IPBAN;
            case "mute", "tempmute" -> Punishment.Type.MUTE;
            case "ipmute" -> Punishment.Type.IPMUTE;
            case "kick" -> Punishment.Type.KICK;
            default -> Punishment.Type.WARN;
        };

        String defReason = plugin.getConfigManager().getPunishments().getString("default-reasons." + type.name().toLowerCase(Locale.ROOT), "Rule Violation");
        String reason = argList.size() > reasonStartIdx ? String.join(" ", argList.subList(reasonStartIdx, argList.size())) : defReason;

        if (isIpAddress(targetInput)) {
            plugin.getPunishmentManager().issuePunishment(sender, null, targetInput, type, durationMs, reason, silent);
        } else {
            resolveOffline(targetInput, target -> plugin.getPunishmentManager().issuePunishment(sender, target, null, type, durationMs, reason, silent));
        }
        return true;
    }
}
