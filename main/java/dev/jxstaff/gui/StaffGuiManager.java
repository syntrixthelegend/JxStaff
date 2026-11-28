package dev.jxstaff.gui;

import dev.jxstaff.JxStaff;
import dev.jxstaff.database.DatabaseManager;
import dev.jxstaff.model.Punishment;
import dev.jxstaff.model.Report;
import dev.jxstaff.util.DurationUtil;
import dev.jxstaff.util.SchedulerUtil;
import dev.jxstaff.util.TextUtil;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.text.SimpleDateFormat;
import java.util.*;

public class StaffGuiManager implements Listener {

    private static class StaffGuiHolder implements InventoryHolder {
        private Inventory inv;
        private final String type;
        private final String targetName;
        private final int page;
        private final Map<Integer, String> commands = new HashMap<>();
        private final Map<Integer, String> actions = new HashMap<>();
        private final Map<Integer, Punishment> punishmentSlots = new HashMap<>();
        private final Map<Integer, Report> reportSlots = new HashMap<>();

        StaffGuiHolder(String type, String targetName, int page) {
            this.type = type;
            this.targetName = targetName;
            this.page = page;
        }

        @Override public Inventory getInventory() { return inv; }
        public void setInventory(Inventory inv) { this.inv = inv; }
    }

    private final JxStaff plugin;

    public StaffGuiManager(JxStaff plugin) {
        this.plugin = plugin;
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    public void openPunishGui(Player staff, String targetName) {
        FileConfiguration gui = plugin.getConfigManager().getGui("punish");
        int rows = Math.max(1, Math.min(6, gui.getInt("rows", 4)));
        StaffGuiHolder holder = new StaffGuiHolder("punish", targetName, 1);
        Inventory inv = Bukkit.createInventory(holder, rows * 9, TextUtil.parse(gui.getString("title", "&0Punish: %target%").replace("%target%", targetName)));
        holder.setInventory(inv);

        fillSlots(inv, gui.getConfigurationSection("filler"));
        ConfigurationSection presets = gui.getConfigurationSection("presets");
        if (presets != null) {
            for (String key : presets.getKeys(false)) {
                ConfigurationSection sec = presets.getConfigurationSection(key);
                if (sec == null) continue;
                int slot = sec.getInt("slot", 0);
                inv.setItem(slot, buildItem(sec, Map.of("%target%", targetName)));
                if (sec.contains("command")) holder.commands.put(slot, sec.getString("command").replace("%target%", targetName));
                if (sec.contains("action")) holder.actions.put(slot, sec.getString("action"));
            }
        }
        SchedulerUtil.runEntity(plugin, staff, () -> staff.openInventory(inv));
    }

    public void openHistoryGui(Player staff, UUID targetUuid, String targetName, int page) {
        plugin.getDatabaseManager().loadHistory(targetUuid, targetName).thenAccept(list ->
                SchedulerUtil.runEntity(plugin, staff, () -> {
                    FileConfiguration gui = plugin.getConfigManager().getGui("history");
                    int rows = Math.max(1, Math.min(6, gui.getInt("rows", 6)));
                    int pageSize = gui.getInt("page-size", 36);
                    int maxPage = Math.max(1, (int) Math.ceil((double) list.size() / pageSize));
                    int safePage = Math.max(1, Math.min(page, maxPage));

                    StaffGuiHolder holder = new StaffGuiHolder("history", targetName, safePage);
                    String title = gui.getString("title", "&0History: %target% (%current_page%/%max_page%)")
                            .replace("%target%", targetName)
                            .replace("%current_page%", String.valueOf(safePage))
                            .replace("%max_page%", String.valueOf(maxPage));
                    Inventory inv = Bukkit.createInventory(holder, rows * 9, TextUtil.parse(title));
                    holder.setInventory(inv);

                    fillSlots(inv, gui.getConfigurationSection("filler"));
                    placeNavButtons(inv, gui, holder, safePage, maxPage);

                    SimpleDateFormat sdf = new SimpleDateFormat(plugin.getConfigManager().getConfig().getString("date-format", "yyyy/MM/dd HH:mm:ss"));
                    long now = System.currentTimeMillis();
                    int start = (safePage - 1) * pageSize;
                    int end = Math.min(start + pageSize, list.size());
                    int idx = 0;

                    for (int slot = 0; slot < inv.getSize() && idx < (end - start); slot++) {
                        if (inv.getItem(slot) != null && inv.getItem(slot).getType() != Material.AIR) continue;
                        Punishment p = list.get(start + idx++);
                        boolean active = p.isCurrentlyActive(now);
                        Material mat = switch (p.getType()) {
                            case BAN, IPBAN -> active ? Material.RED_WOOL : Material.GRAY_WOOL;
                            case MUTE, IPMUTE -> active ? Material.ORANGE_WOOL : Material.GRAY_WOOL;
                            case WARN -> active ? Material.YELLOW_WOOL : Material.GRAY_WOOL;
                            case KICK -> Material.LIGHT_GRAY_WOOL;
                        };
                        ItemStack item = new ItemStack(mat);
                        ItemMeta meta = item.getItemMeta();
                        if (meta != null) {
                            meta.displayName(TextUtil.parse((active ? "&#FF3333" : "&7") + p.getType().name() + " #" + p.getId()));
                            List<String> lore = new ArrayList<>();
                            lore.add("&7Staff: &f" + p.getActorName());
                            lore.add("&7Reason: &f" + p.getReason());
                            lore.add("&7Date: &f" + sdf.format(new Date(p.getCreatedAt())));
                            lore.add("&7Duration: &f" + (p.isPermanent() ? "Permanent" : DurationUtil.formatRemaining(p.getExpiresAt() - now, "Expired")));
                            lore.add("&7Status: " + (active ? "&aActive" : "&cInactive"));
                            if (active && staff.hasPermission("jxstaff.history.revoke")) {
                                lore.add(" ");
                                lore.add("&#FFAA00Click &7» &fRevoke Punishment");
                            }
                            meta.lore(lore.stream().map(TextUtil::parse).toList());
                            item.setItemMeta(meta);
                        }
                        inv.setItem(slot, item);
                        holder.punishmentSlots.put(slot, p);
                    }
                    staff.openInventory(inv);
                })
        );
    }

    public void openReportsGui(Player staff, int page) {
        FileConfiguration gui = plugin.getConfigManager().getGui("reports");
        List<Report> list = plugin.getStaffManager().getOpenReports();
        int rows = Math.max(1, Math.min(6, gui.getInt("rows", 6)));
        int pageSize = gui.getInt("page-size", 36);
        int maxPage = Math.max(1, (int) Math.ceil((double) list.size() / pageSize));
        int safePage = Math.max(1, Math.min(page, maxPage));

        StaffGuiHolder holder = new StaffGuiHolder("reports", "", safePage);
        String title = gui.getString("title", "&0Open Reports (%current_page%/%max_page%)")
                .replace("%current_page%", String.valueOf(safePage))
                .replace("%max_page%", String.valueOf(maxPage));
        Inventory inv = Bukkit.createInventory(holder, rows * 9, TextUtil.parse(title));
        holder.setInventory(inv);

        fillSlots(inv, gui.getConfigurationSection("filler"));
        placeNavButtons(inv, gui, holder, safePage, maxPage);

        int start = (safePage - 1) * pageSize;
        int end = Math.min(start + pageSize, list.size());
        int idx = 0;
        for (int slot = 0; slot < inv.getSize() && idx < (end - start); slot++) {
            if (inv.getItem(slot) != null && inv.getItem(slot).getType() != Material.AIR) continue;
            Report r = list.get(start + idx++);
            ItemStack item = new ItemStack(r.getStatus() == Report.Status.CLAIMED ? Material.YELLOW_CONCRETE : Material.RED_CONCRETE);
            ItemMeta meta = item.getItemMeta();
            if (meta != null) {
                meta.displayName(TextUtil.parse("&#00DDFFReport #" + r.getId() + " &7(" + r.getTargetName() + ")"));
                meta.lore(List.of(
                        "&7Reporter: &f" + r.getReporterName(),
                        "&7Target: &f" + r.getTargetName(),
                        "&7Reason: &f" + r.getReason(),
                        "&7Status: &f" + r.getStatus().name() + (r.getClaimedBy() != null ? " (" + r.getClaimedBy() + ")" : ""),
                        " ",
                        "&#00DDFFLeft Click &7» &fClaim & Teleport",
                        "&#FF3333Right Click &7» &fOpen Punish GUI",
                        "&#33FF33Shift Click &7» &fMark Resolved"
                ).stream().map(TextUtil::parse).toList());
                item.setItemMeta(meta);
            }
            inv.setItem(slot, item);
            holder.reportSlots.put(slot, r);
        }
        SchedulerUtil.runEntity(plugin, staff, () -> staff.openInventory(inv));
    }

    public void openAltsGui(Player staff, UUID targetUuid, String targetName) {
        plugin.getDatabaseManager().findAlts(targetUuid, targetName).thenAccept(alts ->
                SchedulerUtil.runEntity(plugin, staff, () -> {
                    FileConfiguration gui = plugin.getConfigManager().getGui("alts");
                    int rows = Math.max(1, Math.min(6, gui.getInt("rows", 4)));
                    StaffGuiHolder holder = new StaffGuiHolder("alts", targetName, 1);
                    Inventory inv = Bukkit.createInventory(holder, rows * 9, TextUtil.parse(gui.getString("title", "&0Alts: %target%").replace("%target%", targetName)));
                    holder.setInventory(inv);

                    fillSlots(inv, gui.getConfigurationSection("filler"));
                    placeNavButtons(inv, gui, holder, 1, 1);

                    long now = System.currentTimeMillis();
                    int slot = 9;
                    for (DatabaseManager.AltAccount alt : alts) {
                        if (slot >= 27) break;
                        boolean online = Bukkit.getPlayer(alt.uuid()) != null;
                        boolean banned = plugin.getPunishmentManager().getActiveBan(alt.uuid(), alt.ip(), now) != null;
                        boolean muted = plugin.getPunishmentManager().getActiveMute(alt.uuid(), alt.ip(), now) != null;

                        Material mat = banned ? Material.RED_WOOL : (online ? Material.LIME_WOOL : Material.LIGHT_GRAY_WOOL);
                        ItemStack item = new ItemStack(mat);
                        ItemMeta meta = item.getItemMeta();
                        if (meta != null) {
                            meta.displayName(TextUtil.parse((banned ? "&#FF3333" : (online ? "&#33FF33" : "&7")) + alt.name()));
                            meta.lore(List.of(
                                    "&7Status: " + (online ? "&aOnline" : "&7Offline"),
                                    "&7Banned: " + (banned ? "&cYes" : "&aNo"),
                                    "&7Muted: " + (muted ? "&6Yes" : "&aNo")
                            ).stream().map(TextUtil::parse).toList());
                            item.setItemMeta(meta);
                        }
                        inv.setItem(slot++, item);
                    }
                    staff.openInventory(inv);
                })
        );
    }

    private void fillSlots(Inventory inv, ConfigurationSection sec) {
        if (sec == null) return;
        ItemStack item = buildItem(sec, Map.of());
        for (Object obj : sec.getList("slot", List.of())) {
            String s = String.valueOf(obj).trim();
            if (s.contains("-")) {
                String[] parts = s.split("-");
                int a = Integer.parseInt(parts[0].trim()), b = Integer.parseInt(parts[1].trim());
                for (int i = Math.min(a, b); i <= Math.max(a, b); i++) {
                    if (i >= 0 && i < inv.getSize()) inv.setItem(i, item);
                }
            } else {
                int i = Integer.parseInt(s);
                if (i >= 0 && i < inv.getSize()) inv.setItem(i, item);
            }
        }
    }

    private void placeNavButtons(Inventory inv, FileConfiguration gui, StaffGuiHolder holder, int page, int maxPage) {
        if (page > 1 && gui.isConfigurationSection("previous-page")) {
            int s = gui.getInt("previous-page.slot", 48);
            inv.setItem(s, buildItem(gui.getConfigurationSection("previous-page"), Map.of()));
            holder.actions.put(s, "prev");
        }
        if (page < maxPage && gui.isConfigurationSection("next-page")) {
            int s = gui.getInt("next-page.slot", 50);
            inv.setItem(s, buildItem(gui.getConfigurationSection("next-page"), Map.of()));
            holder.actions.put(s, "next");
        }
        if (gui.isConfigurationSection("close")) {
            int s = gui.getInt("close.slot", 49);
            inv.setItem(s, buildItem(gui.getConfigurationSection("close"), Map.of()));
            holder.actions.put(s, "close");
        }
    }

    private ItemStack buildItem(ConfigurationSection sec, Map<String, String> ph) {
        Material mat = Material.matchMaterial(sec.getString("material", "STONE").toUpperCase());
        if (mat == null) mat = Material.STONE;
        ItemStack item = new ItemStack(mat);
        ItemMeta meta = item.getItemMeta();
        if (meta != null) {
            if (sec.contains("name")) meta.displayName(TextUtil.parse(apply(sec.getString("name", ""), ph)));
            if (sec.contains("lore")) meta.lore(sec.getStringList("lore").stream().map(l -> TextUtil.parse(apply(l, ph))).toList());
            item.setItemMeta(meta);
        }
        return item;
    }

    private String apply(String s, Map<String, String> ph) {
        String r = s;
        for (var e : ph.entrySet()) r = r.replace(e.getKey(), e.getValue());
        return r;
    }

    @EventHandler
    public void onDrag(InventoryDragEvent event) {
        if (event.getInventory().getHolder() instanceof StaffGuiHolder) event.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent event) {
        if (!(event.getInventory().getHolder() instanceof StaffGuiHolder holder)) return;
        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player staff)) return;
        if (event.getClickedInventory() == null || !event.getClickedInventory().equals(event.getInventory())) return;
        int slot = event.getRawSlot();

        if (holder.commands.containsKey(slot)) {
            String cmd = holder.commands.get(slot);
            staff.closeInventory();
            SchedulerUtil.runEntity(plugin, staff, () -> staff.performCommand(cmd));
            return;
        }

        String act = holder.actions.get(slot);
        if (act != null) {
            switch (act) {
                case "close" -> staff.closeInventory();
                case "history" -> SchedulerUtil.runAsync(plugin, () -> {
                    OfflinePlayer t = Bukkit.getOfflinePlayer(holder.targetName);
                    openHistoryGui(staff, t.getUniqueId(), holder.targetName, 1);
                });
                case "alts" -> SchedulerUtil.runAsync(plugin, () -> {
                    OfflinePlayer t = Bukkit.getOfflinePlayer(holder.targetName);
                    openAltsGui(staff, t.getUniqueId(), holder.targetName);
                });
                case "prev" -> {
                    if (holder.type.equals("reports")) openReportsGui(staff, holder.page - 1);
                    else SchedulerUtil.runAsync(plugin, () -> openHistoryGui(staff, Bukkit.getOfflinePlayer(holder.targetName).getUniqueId(), holder.targetName, holder.page - 1));
                }
                case "next" -> {
                    if (holder.type.equals("reports")) openReportsGui(staff, holder.page + 1);
                    else SchedulerUtil.runAsync(plugin, () -> openHistoryGui(staff, Bukkit.getOfflinePlayer(holder.targetName).getUniqueId(), holder.targetName, holder.page + 1));
                }
            }
            return;
        }

        if (holder.punishmentSlots.containsKey(slot) && staff.hasPermission("jxstaff.history.revoke")) {
            Punishment p = holder.punishmentSlots.get(slot);
            if (p.isCurrentlyActive(System.currentTimeMillis())) {
                plugin.getPunishmentManager().revokeById(p.getId(), staff.getName(), "Revoked via History GUI")
                        .thenRun(() -> SchedulerUtil.runAsync(plugin, () ->
                                openHistoryGui(staff, Bukkit.getOfflinePlayer(holder.targetName).getUniqueId(), holder.targetName, holder.page)));
            }
            return;
        }

        if (holder.reportSlots.containsKey(slot)) {
            Report r = holder.reportSlots.get(slot);
            if (event.getClick().isShiftClick()) {
                plugin.getStaffManager().resolveReport(r, staff);
                openReportsGui(staff, holder.page);
            } else if (event.getClick().isRightClick()) {
                openPunishGui(staff, r.getTargetName());
            } else {
                plugin.getStaffManager().claimReport(r, staff);
                Player target = Bukkit.getPlayer(r.getTargetUuid());
                if (target != null) staff.teleportAsync(target.getLocation());
                else openReportsGui(staff, holder.page);
            }
        }
    }
}
