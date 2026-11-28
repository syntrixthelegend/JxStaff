package dev.jxstaff.manager;

import dev.jxstaff.JxStaff;
import dev.jxstaff.model.Punishment;
import dev.jxstaff.util.DurationUtil;
import dev.jxstaff.util.SchedulerUtil;
import dev.jxstaff.util.TextUtil;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerJoinEvent;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;

public class PunishmentManager implements Listener {

    private final JxStaff plugin;
    private final List<Punishment> activePunishments = new CopyOnWriteArrayList<>();

    public PunishmentManager(JxStaff plugin) {
        this.plugin = plugin;
    }

    public void reloadActivePunishments() {
        List<Punishment> loaded = plugin.getDatabaseManager().loadActivePunishments();
        activePunishments.clear();
        activePunishments.addAll(loaded);
    }

    public void initialize() {
        reloadActivePunishments();
        Bukkit.getPluginManager().registerEvents(this, plugin);

        // Periodic expiry cleanup
        SchedulerUtil.runAsyncTimer(plugin, () -> {
            long now = System.currentTimeMillis();
            for (Punishment p : activePunishments) {
                if (p.isExpired(now)) {
                    p.setActive(false);
                    activePunishments.remove(p);
                    plugin.getDatabaseManager().revokePunishment(p.getId(), "SYSTEM", "Expired", now);
                }
            }
        }, 20L * 15, 20L * 15);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID uuid = event.getUniqueId();
        String ip = event.getAddress().getHostAddress();
        long now = System.currentTimeMillis();

        Punishment ban = getActiveBan(uuid, ip, now);
        if (ban != null) {
            Component screen = buildScreen(ban.getType() == Punishment.Type.IPBAN ? "screens.ipban" : "screens.ban", ban, now);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, screen);
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        if (p.getAddress() != null && p.getAddress().getAddress() != null) {
            plugin.getDatabaseManager().recordPlayerIp(p.getUniqueId(), p.getName(), p.getAddress().getAddress().getHostAddress());
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player p = event.getPlayer();
        String ip = p.getAddress() != null && p.getAddress().getAddress() != null ? p.getAddress().getAddress().getHostAddress() : null;
        long now = System.currentTimeMillis();
        Punishment mute = getActiveMute(p.getUniqueId(), ip, now);
        if (mute != null) {
            event.setCancelled(true);
            String dur = mute.isPermanent()
                    ? plugin.getConfigManager().getRawLang("permanent", "Permanent")
                    : DurationUtil.formatRemaining(mute.getExpiresAt() - now, "Permanent");
            p.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + plugin.getConfigManager().getRawLang("muted-chat", "You are muted!")
                    .replace("%duration%", dur)
                    .replace("%reason%", mute.getReason())));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player p = event.getPlayer();
        String cmd = event.getMessage().split(" ")[0].toLowerCase(Locale.ROOT).replace("/", "");
        List<String> blocked = plugin.getConfigManager().getPunishments().getStringList("muted-blocked-commands");
        if (!blocked.contains(cmd)) return;

        String ip = p.getAddress() != null && p.getAddress().getAddress() != null ? p.getAddress().getAddress().getHostAddress() : null;
        long now = System.currentTimeMillis();
        Punishment mute = getActiveMute(p.getUniqueId(), ip, now);
        if (mute != null) {
            event.setCancelled(true);
            String dur = mute.isPermanent()
                    ? plugin.getConfigManager().getRawLang("permanent", "Permanent")
                    : DurationUtil.formatRemaining(mute.getExpiresAt() - now, "Permanent");
            p.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + plugin.getConfigManager().getRawLang("muted-chat", "You are muted!")
                    .replace("%duration%", dur)
                    .replace("%reason%", mute.getReason())));
        }
    }

    public Punishment getActiveBan(UUID uuid, String ip, long now) {
        for (Punishment p : activePunishments) {
            if (!p.isCurrentlyActive(now)) continue;
            if (p.getType() == Punishment.Type.BAN && uuid != null && uuid.equals(p.getTargetUuid())) return p;
            if (p.getType() == Punishment.Type.IPBAN && ip != null && ip.equals(p.getTargetIp())) return p;
        }
        return null;
    }

    public Punishment getActiveMute(UUID uuid, String ip, long now) {
        for (Punishment p : activePunishments) {
            if (!p.isCurrentlyActive(now)) continue;
            if (p.getType() == Punishment.Type.MUTE && uuid != null && uuid.equals(p.getTargetUuid())) return p;
            if (p.getType() == Punishment.Type.IPMUTE && ip != null && ip.equals(p.getTargetIp())) return p;
        }
        return null;
    }

    public void issuePunishment(CommandSender actor, OfflinePlayer target, String targetIp,
                                Punishment.Type type, long durationMillis, String reason, boolean silent) {
        if (target != null && target.isOnline() && target.getPlayer() != null && target.getPlayer().hasPermission("jxstaff.exempt") && !actor.hasPermission("jxstaff.admin")) {
            actor.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + plugin.getConfigManager().getRawLang("exempt", "Exempt!").replace("%player%", target.getName() != null ? target.getName() : "Player")));
            return;
        }

        UUID targetUuid = target != null ? target.getUniqueId() : null;
        String targetName = target != null && target.getName() != null ? target.getName() : (targetIp != null ? targetIp : "Unknown");
        String resolvedOnlineIp = targetIp;
        if (resolvedOnlineIp == null && target != null && target.isOnline() && target.getPlayer() != null && target.getPlayer().getAddress() != null) {
            resolvedOnlineIp = target.getPlayer().getAddress().getAddress().getHostAddress();
        }
        final String initialIp = resolvedOnlineIp;
        SchedulerUtil.runAsync(plugin, () -> {
            String finalIp = initialIp;
            if (finalIp == null && targetUuid != null) {
                finalIp = plugin.getDatabaseManager().getPlayerLastIp(targetUuid);
            }
            issuePunishmentResolved(actor, target, targetUuid, targetName, finalIp, type, durationMillis, reason, silent);
        });
    }

    private void issuePunishmentResolved(CommandSender actor, OfflinePlayer target, UUID targetUuid, String targetName,
                                         String targetIp, Punishment.Type type, long durationMillis, String reason, boolean silent) {
        UUID actorUuid = actor instanceof Player pl ? pl.getUniqueId() : null;
        String actorName = actor.getName();
        long now = System.currentTimeMillis();
        long expiresAt = durationMillis > 0 ? now + durationMillis : 0L;
        String server = plugin.getConfigManager().getConfig().getString("server-name", "survival");

        Punishment punishment = new Punishment(-1, targetUuid, targetName, targetIp, actorUuid, actorName,
                type, reason, server, now, expiresAt, type != Punishment.Type.KICK, null, null, 0L, silent);

        if (punishment.isActive()) {
            activePunishments.add(punishment);
        }

        plugin.getDatabaseManager().insertPunishment(punishment).thenAccept(id -> {
            String durText = durationMillis > 0
                    ? DurationUtil.formatRemaining(durationMillis, "Permanent")
                    : plugin.getConfigManager().getRawLang("permanent", "Permanent");

            String bcKey = switch (type) {
                case BAN, IPBAN -> "broadcast.ban";
                case MUTE, IPMUTE -> "broadcast.mute";
                case KICK -> "broadcast.kick";
                case WARN -> "broadcast.warn";
            };
            String bcRaw = (silent ? plugin.getConfigManager().getRawLang("broadcast.silent-prefix", "[Silent] ") : "")
                    + plugin.getConfigManager().getRawLang(bcKey, "%player% punished by %staff%")
                    .replace("%player%", targetName)
                    .replace("%staff%", actorName)
                    .replace("%duration%", durText)
                    .replace("%reason%", reason);
            Component bcComp = TextUtil.parse(bcRaw);

            for (Player online : Bukkit.getOnlinePlayers()) {
                if (!silent || online.hasPermission("jxstaff.notify")) {
                    SchedulerUtil.runEntity(plugin, online, () -> online.sendMessage(bcComp));
                }
            }
            Bukkit.getConsoleSender().sendMessage(bcComp);

            if (target != null && target.isOnline() && target.getPlayer() != null) {
                Player onlineTarget = target.getPlayer();
                SchedulerUtil.runEntity(plugin, onlineTarget, () -> {
                    if (!onlineTarget.isOnline()) return;
                    if (type == Punishment.Type.BAN || type == Punishment.Type.IPBAN) {
                        onlineTarget.kick(buildScreen(type == Punishment.Type.IPBAN ? "screens.ipban" : "screens.ban", punishment, now));
                    } else if (type == Punishment.Type.KICK) {
                        onlineTarget.kick(buildScreen("screens.kick", punishment, now));
                    } else if (type == Punishment.Type.WARN) {
                        onlineTarget.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                                + plugin.getConfigManager().getRawLang("warn-target", "Warned!")
                                .replace("%staff%", actorName).replace("%reason%", reason)));
                    }
                });
            }

            String hookKey = switch (type) {
                case BAN, IPBAN -> "ban";
                case MUTE, IPMUTE -> "mute";
                case KICK -> "kick";
                case WARN -> "warn";
            };
            plugin.getDiscordWebhookManager().send(hookKey, Map.of(
                    "%id%", String.valueOf(punishment.getId()),
                    "%player%", targetName,
                    "%staff%", actorName,
                    "%duration%", durText,
                    "%reason%", reason
            ));

            if (type == Punishment.Type.WARN && targetUuid != null) {
                checkWarnEscalation(targetUuid, targetName);
            }
        });
    }

    private void checkWarnEscalation(UUID targetUuid, String targetName) {
        var cfg = plugin.getConfigManager().getPunishments();
        if (!cfg.getBoolean("warn-escalation.enabled", true)) return;

        long now = System.currentTimeMillis();
        long activeWarns = activePunishments.stream()
                .filter(p -> p.getType() == Punishment.Type.WARN && p.isCurrentlyActive(now) && targetUuid.equals(p.getTargetUuid()))
                .count();

        String cmd = cfg.getString("warn-escalation.actions." + activeWarns);
        if (cmd != null && !cmd.isBlank()) {
            String finalCmd = cmd.replace("%player%", targetName);
            SchedulerUtil.runSync(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), finalCmd));
        }
    }

    public boolean revokeByTarget(CommandSender actor, OfflinePlayer target, String ip, Punishment.Type... types) {
        long now = System.currentTimeMillis();
        Set<Punishment.Type> typeSet = Set.of(types);
        boolean any = false;
        for (Punishment p : activePunishments) {
            if (!typeSet.contains(p.getType()) || !p.isCurrentlyActive(now)) continue;
            boolean matchUuid = target != null && target.getUniqueId().equals(p.getTargetUuid());
            boolean matchIp = ip != null && ip.equals(p.getTargetIp());
            if (matchUuid || matchIp) {
                p.setActive(false);
                activePunishments.remove(p);
                plugin.getDatabaseManager().revokePunishment(p.getId(), actor.getName(), "Revoked", now);
                any = true;
            }
        }
        return any;
    }

    public CompletableFuture<Void> revokeById(int id, String staffName, String reason) {
        long now = System.currentTimeMillis();
        activePunishments.removeIf(p -> {
            if (p.getId() == id) {
                p.setActive(false);
                return true;
            }
            return false;
        });
        return plugin.getDatabaseManager().revokePunishment(id, staffName, reason, now);
    }

    public List<Punishment> getActivePunishments() {
        return Collections.unmodifiableList(activePunishments);
    }

    private Component buildScreen(String path, Punishment p, long now) {
        List<String> lines = plugin.getConfigManager().getPunishments().getStringList(path);
        String dur = p.isPermanent()
                ? plugin.getConfigManager().getRawLang("permanent", "Permanent")
                : DurationUtil.formatRemaining(p.getExpiresAt() - now, "Permanent");
        String joined = String.join("\n", lines)
                .replace("%reason%", p.getReason())
                .replace("%staff%", p.getActorName())
                .replace("%duration%", dur)
                .replace("%id%", String.valueOf(p.getId()));
        return TextUtil.parse(joined);
    }
}
