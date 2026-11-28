package dev.jxstaff.manager;

import dev.jxstaff.JxStaff;
import dev.jxstaff.model.Report;
import dev.jxstaff.util.SchedulerUtil;
import dev.jxstaff.util.TextUtil;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.entity.EntityTargetLivingEntityEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.*;
import org.bukkit.event.vehicle.VehicleEnterEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.util.io.BukkitObjectInputStream;
import org.bukkit.util.io.BukkitObjectOutputStream;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

public class StaffManager implements Listener {

    private final JxStaff plugin;
    private record SavedSession(ItemStack[] contents, GameMode gameMode) {}
    private final Set<UUID> staffModePlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, SavedSession> localSessions = new ConcurrentHashMap<>();
    private final Set<UUID> vanishedPlayers = ConcurrentHashMap.newKeySet();
    private final Set<UUID> frozenPlayers = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Long> reportCooldowns = new ConcurrentHashMap<>();
    private final List<Report> openReports = new CopyOnWriteArrayList<>();

    public StaffManager(JxStaff plugin) {
        this.plugin = plugin;
    }

    public void initialize() {
        openReports.clear();
        openReports.addAll(plugin.getDatabaseManager().loadOpenReports());
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public boolean toggleStaffMode(Player player) {
        UUID uuid = player.getUniqueId();
        if (staffModePlayers.contains(uuid)) {
            staffModePlayers.remove(uuid);
            restoreSession(player);
            player.sendMessage(plugin.getConfigManager().getMessage("staffmode-off"));
            return false;
        }

        staffModePlayers.add(uuid);
        ItemStack[] raw = player.getInventory().getContents();
        ItemStack[] cloned = new ItemStack[raw.length];
        for (int i = 0; i < raw.length; i++) if (raw[i] != null) cloned[i] = raw[i].clone();
        localSessions.put(uuid, new SavedSession(cloned, player.getGameMode()));
        String serializedInv = serializeContents(raw);
        String gm = player.getGameMode().name();
        plugin.getDatabaseManager().saveStaffSession(uuid, serializedInv, gm);

        player.getInventory().clear();
        player.setGameMode(GameMode.CREATIVE);
        equipStaffHotbar(player);
        if (!isVanished(uuid)) {
            setVanished(player, true);
        }
        player.sendMessage(plugin.getConfigManager().getMessage("staffmode-on"));
        return true;
    }

    private void restoreSession(Player player) {
        SavedSession local = localSessions.remove(player.getUniqueId());
        player.getInventory().clear();
        if (local != null) {
            player.getInventory().setContents(local.contents());
            player.setGameMode(local.gameMode());
            SchedulerUtil.runAsync(plugin, () -> plugin.getDatabaseManager().popStaffSession(player.getUniqueId()));
        } else {
            String[] session = plugin.getDatabaseManager().popStaffSession(player.getUniqueId());
            if (session != null) {
                ItemStack[] contents = deserializeContents(session[0]);
                if (contents != null) player.getInventory().setContents(contents);
                try { player.setGameMode(GameMode.valueOf(session[1])); } catch (Exception ignored) { player.setGameMode(GameMode.SURVIVAL); }
            } else {
                player.setGameMode(GameMode.SURVIVAL);
            }
        }
        if (isVanished(player.getUniqueId())) {
            setVanished(player, false);
        }
    }

    private void equipStaffHotbar(Player player) {
        var cfg = plugin.getConfigManager().getStaffmode().getConfigurationSection("hotbar");
        if (cfg == null) return;
        for (String key : cfg.getKeys(false)) {
            ConfigurationSection sec = cfg.getConfigurationSection(key);
            if (sec == null) continue;
            int slot = sec.getInt("slot", 0);
            Material mat = Material.matchMaterial(sec.getString("material", "STONE").toUpperCase());
            if (mat == null) mat = Material.STONE;
            ItemStack item = new ItemStack(mat);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse(sec.getString("name", key)));
                meta.lore(sec.getStringList("lore").stream().map(TextUtil::parse).toList());
                item.setItemMeta(meta);
            }
            player.getInventory().setItem(slot, item);
        }
    }

    public boolean isStaffMode(UUID uuid) { return staffModePlayers.contains(uuid); }
    public boolean isVanished(UUID uuid) { return vanishedPlayers.contains(uuid); }
    public boolean isFrozen(UUID uuid) { return frozenPlayers.contains(uuid); }

    public void setVanished(Player player, boolean vanish) {
        if (vanish) {
            vanishedPlayers.add(player.getUniqueId());
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (!other.hasPermission("jxstaff.vanish.see") && !other.equals(player)) {
                    SchedulerUtil.runEntity(plugin, other, () -> other.hidePlayer(plugin, player));
                }
            }
            player.sendMessage(plugin.getConfigManager().getMessage("vanish-on"));
        } else {
            vanishedPlayers.remove(player.getUniqueId());
            for (Player other : Bukkit.getOnlinePlayers()) {
                SchedulerUtil.runEntity(plugin, other, () -> other.showPlayer(plugin, player));
            }
            player.sendMessage(plugin.getConfigManager().getMessage("vanish-off"));
        }
    }

    public boolean toggleFreeze(Player staff, Player target) {
        if (target.hasPermission("jxstaff.freeze.bypass") && !staff.hasPermission("jxstaff.admin")) {
            staff.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + plugin.getConfigManager().getRawLang("exempt", "Exempt!").replace("%player%", target.getName())));
            return false;
        }
        UUID uuid = target.getUniqueId();
        if (frozenPlayers.remove(uuid)) {
            staff.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                    + plugin.getConfigManager().getRawLang("unfrozen-staff", "Unfroze %player%").replace("%player%", target.getName())));
            target.sendMessage(plugin.getConfigManager().getMessage("unfrozen-target"));
            return false;
        }
        frozenPlayers.add(uuid);
        staff.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                + plugin.getConfigManager().getRawLang("frozen-staff", "Froze %player%").replace("%player%", target.getName())));
        target.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                + plugin.getConfigManager().getRawLang("frozen-target", "Frozen!").replace("%staff%", staff.getName())));
        var cfg = plugin.getConfigManager().getConfig();
        target.showTitle(Title.title(
                TextUtil.parse(cfg.getString("freeze.title", "&cYOU ARE FROZEN")),
                TextUtil.parse(cfg.getString("freeze.subtitle", "&fDo not log out!"))
        ));
        plugin.getDiscordWebhookManager().send("freeze", Map.of("%player%", target.getName(), "%staff%", staff.getName()));
        return true;
    }

    public void submitReport(Player reporter, Player target, String reason) {
        long now = System.currentTimeMillis();
        long cdMs = plugin.getConfigManager().getConfig().getLong("report.cooldown-seconds", 60L) * 1000L;
        if (now - reportCooldowns.getOrDefault(reporter.getUniqueId(), 0L) < cdMs) {
            reporter.sendMessage(plugin.getConfigManager().getMessage("report-cooldown"));
            return;
        }
        reportCooldowns.put(reporter.getUniqueId(), now);

        String server = plugin.getConfigManager().getConfig().getString("server-name", "survival");
        Report report = new Report(-1, reporter.getUniqueId(), reporter.getName(), target.getUniqueId(),
                target.getName(), reason, server, Report.Status.OPEN, null, now);
        openReports.add(0, report);
        plugin.getDatabaseManager().insertReport(report);

        reporter.sendMessage(TextUtil.parse(plugin.getConfigManager().getConfig().getString("prefix", "")
                + plugin.getConfigManager().getRawLang("report-sent", "Report sent!").replace("%player%", target.getName())));

        var notify = TextUtil.parse(plugin.getConfigManager().getRawLang("report-notify", "%reporter% reported %player%: %reason%")
                .replace("%reporter%", reporter.getName())
                .replace("%player%", target.getName())
                .replace("%reason%", reason));
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (p.hasPermission("jxstaff.reports")) {
                SchedulerUtil.runEntity(plugin, p, () -> p.sendMessage(notify));
            }
        }
        plugin.getDiscordWebhookManager().send("report", Map.of(
                "%reporter%", reporter.getName(), "%player%", target.getName(), "%reason%", reason
        ));
    }

    public List<Report> getOpenReports() { return Collections.unmodifiableList(openReports); }

    public void claimReport(Report report, Player staff) {
        report.setStatus(Report.Status.CLAIMED);
        report.setClaimedBy(staff.getName());
        plugin.getDatabaseManager().updateReportStatus(report.getId(), Report.Status.CLAIMED, staff.getName());
    }

    public void resolveReport(Report report, Player staff) {
        report.setStatus(Report.Status.RESOLVED);
        openReports.remove(report);
        plugin.getDatabaseManager().updateReportStatus(report.getId(), Report.Status.RESOLVED, staff.getName());
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player joined = event.getPlayer();
        // Restore crashed staff session if present
        SchedulerUtil.runAsync(plugin, () -> {
            String[] crashed = plugin.getDatabaseManager().popStaffSession(joined.getUniqueId());
            if (crashed != null) {
                SchedulerUtil.runEntity(plugin, joined, () -> {
                    ItemStack[] contents = deserializeContents(crashed[0]);
                    if (contents != null) joined.getInventory().setContents(contents);
                    try { joined.setGameMode(GameMode.valueOf(crashed[1])); } catch (Exception ignored) {}
                });
            }
        });
        if (!joined.hasPermission("jxstaff.vanish.see")) {
            for (UUID vUuid : vanishedPlayers) {
                Player vanished = Bukkit.getPlayer(vUuid);
                if (vanished != null) joined.hidePlayer(plugin, vanished);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player p = event.getPlayer();
        UUID uuid = p.getUniqueId();
        if (staffModePlayers.remove(uuid)) {
            restoreSession(p);
        }
        vanishedPlayers.remove(uuid);
        if (frozenPlayers.remove(uuid)) {
            String cmd = plugin.getConfigManager().getConfig().getString("freeze.on-logout-command", "");
            if (!cmd.isBlank()) {
                String finalCmd = cmd.replace("%player%", p.getName());
                SchedulerUtil.runSync(plugin, () -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), finalCmd));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            if (event.getFrom().getBlockX() != event.getTo().getBlockX()
                    || event.getFrom().getBlockY() != event.getTo().getBlockY()
                    || event.getFrom().getBlockZ() != event.getTo().getBlockZ()) {
                event.setTo(event.getFrom());
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId()) || staffModePlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId()) || staffModePlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && (frozenPlayers.contains(p.getUniqueId()) || staffModePlayers.contains(p.getUniqueId()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onAttack(EntityDamageByEntityEvent event) {
        if (event.getDamager() instanceof Player p && (frozenPlayers.contains(p.getUniqueId()) || vanishedPlayers.contains(p.getUniqueId()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onPickup(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p && (vanishedPlayers.contains(p.getUniqueId()) || staffModePlayers.contains(p.getUniqueId()) || frozenPlayers.contains(p.getUniqueId()))) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onTarget(EntityTargetLivingEntityEvent event) {
        if (event.getTarget() instanceof Player p && vanishedPlayers.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenCommand(PlayerCommandPreprocessEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
            event.getPlayer().sendMessage(plugin.getConfigManager().getMessage("frozen-target").replaceText(b -> b.matchLiteral("%staff%").replacement("Staff")));
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenTeleport(PlayerTeleportEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            if (event.getCause() == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                    || event.getCause() == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT
                    || event.getCause() == PlayerTeleportEvent.TeleportCause.NETHER_PORTAL
                    || event.getCause() == PlayerTeleportEvent.TeleportCause.END_PORTAL) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenVehicle(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player p && frozenPlayers.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenSwap(PlayerSwapHandItemsEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId()) || staffModePlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenInteract(PlayerInteractEvent event) {
        if (frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onFrozenInvOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player p && frozenPlayers.contains(p.getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInvClickProtect(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        if (frozenPlayers.contains(viewer.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (event.getInventory().getHolder() instanceof Player owner && !owner.equals(viewer)) {
            boolean isEnder = event.getInventory().equals(owner.getEnderChest());
            String perm = isEnder ? "jxstaff.ecsee.edit" : "jxstaff.invsee.edit";
            if (!viewer.hasPermission(perm)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void onInvDragProtect(InventoryDragEvent event) {
        if (!(event.getWhoClicked() instanceof Player viewer)) return;
        if (frozenPlayers.contains(viewer.getUniqueId())) {
            event.setCancelled(true);
            return;
        }
        if (event.getInventory().getHolder() instanceof Player owner && !owner.equals(viewer)) {
            boolean isEnder = event.getInventory().equals(owner.getEnderChest());
            String perm = isEnder ? "jxstaff.ecsee.edit" : "jxstaff.invsee.edit";
            if (!viewer.hasPermission(perm)) {
                event.setCancelled(true);
            }
        }
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent event) {
        if (staffModePlayers.contains(event.getPlayer().getUniqueId()) || frozenPlayers.contains(event.getPlayer().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    @EventHandler
    public void onStaffInteract(PlayerInteractEntityEvent event) {
        Player staff = event.getPlayer();
        if (!staffModePlayers.contains(staff.getUniqueId())) return;
        if (!(event.getRightClicked() instanceof Player target)) return;

        int slot = staff.getInventory().getHeldItemSlot();
        var cfg = plugin.getConfigManager().getStaffmode().getConfigurationSection("hotbar");
        if (cfg == null) return;
        if (slot == cfg.getInt("freeze.slot", 0)) {
            toggleFreeze(staff, target);
        } else if (slot == cfg.getInt("inspect.slot", 1)) {
            staff.openInventory(target.getInventory());
        } else if (slot == cfg.getInt("punish.slot", 2)) {
            plugin.getStaffGuiManager().openPunishGui(staff, target.getName());
        }
    }

    @EventHandler
    public void onStaffItemUse(PlayerInteractEvent event) {
        Player staff = event.getPlayer();
        if (!staffModePlayers.contains(staff.getUniqueId())) return;
        int slot = staff.getInventory().getHeldItemSlot();
        var cfg = plugin.getConfigManager().getStaffmode().getConfigurationSection("hotbar");
        if (cfg == null) return;
        if (slot == cfg.getInt("reports.slot", 4)) {
            event.setCancelled(true);
            plugin.getStaffGuiManager().openReportsGui(staff, 1);
        } else if (slot == cfg.getInt("random-tp.slot", 7)) {
            event.setCancelled(true);
            List<Player> others = Bukkit.getOnlinePlayers().stream()
                    .filter(p -> !p.equals(staff)).map(p -> (Player) p).toList();
            if (!others.isEmpty()) {
                Player pick = others.get(new Random().nextInt(others.size()));
                staff.teleportAsync(pick.getLocation());
            }
        } else if (slot == cfg.getInt("vanish.slot", 8)) {
            event.setCancelled(true);
            setVanished(staff, !isVanished(staff.getUniqueId()));
        }
    }

    private String serializeContents(ItemStack[] items) {
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             BukkitObjectOutputStream oos = new BukkitObjectOutputStream(bos)) {
            oos.writeInt(items.length);
            for (ItemStack item : items) oos.writeObject(item);
            return Base64.getEncoder().encodeToString(bos.toByteArray());
        } catch (Exception e) {
            return "";
        }
    }

    private ItemStack[] deserializeContents(String data) {
        if (data == null || data.isBlank()) return null;
        try (ByteArrayInputStream bis = new ByteArrayInputStream(Base64.getDecoder().decode(data));
             BukkitObjectInputStream ois = new BukkitObjectInputStream(bis)) {
            int len = ois.readInt();
            ItemStack[] items = new ItemStack[len];
            for (int i = 0; i < len; i++) items[i] = (ItemStack) ois.readObject();
            return items;
        } catch (Exception e) {
            return null;
        }
    }
}
