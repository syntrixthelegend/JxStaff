package dev.jxstaff.database;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import dev.jxstaff.JxStaff;
import dev.jxstaff.model.Punishment;
import dev.jxstaff.model.Report;
import dev.jxstaff.model.StaffNote;
import org.bukkit.configuration.file.FileConfiguration;

import java.io.File;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;

public class DatabaseManager {

    public record AltAccount(UUID uuid, String name, String ip, long lastSeen) {}

    private final JxStaff plugin;
    private HikariDataSource dataSource;
    private String prefix;
    private String dbType;
    private final ExecutorService writeExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "JxStaff-DB-Writer");
        t.setDaemon(false);
        return t;
    });

    public DatabaseManager(JxStaff plugin) {
        this.plugin = plugin;
    }

    public boolean initialize() {
        FileConfiguration cfg = plugin.getConfigManager().getConfig();
        this.dbType = cfg.getString("database.type", "h2").toLowerCase(Locale.ROOT);
        this.prefix = cfg.getString("database.prefix", "jxstaff") + "_";

        HikariConfig hikari = new HikariConfig();
        hikari.setPoolName("JxStaff-Pool");
        hikari.setMaximumPoolSize(cfg.getInt("database.pool.maximum-pool-size", 10));
        hikari.setMinimumIdle(cfg.getInt("database.pool.minimum-idle", 5));
        hikari.setMaxLifetime(cfg.getLong("database.pool.maximum-lifetime", 1800000));
        long keepalive = cfg.getLong("database.pool.keepalive-time", 60000);
        if (keepalive > 0) hikari.setKeepaliveTime(keepalive);
        hikari.setConnectionTimeout(cfg.getLong("database.pool.connection-timeout", 5000));

        switch (dbType) {
            case "mysql" -> {
                String host = cfg.getString("database.address", "127.0.0.1");
                int port = cfg.getInt("database.port", 3306);
                String database = cfg.getString("database.database", "minecraft");
                hikari.setDriverClassName("com.mysql.cj.jdbc.Driver");
                hikari.setJdbcUrl("jdbc:mysql://" + host + ":" + port + "/" + database
                        + "?useSSL=false&allowPublicKeyRetrieval=true&autoReconnect=true&useUnicode=true&characterEncoding=UTF-8");
                hikari.setUsername(cfg.getString("database.username", "root"));
                hikari.setPassword(cfg.getString("database.password", ""));
            }
            case "sqlite" -> {
                File dbFile = new File(plugin.getDataFolder(), "database.db");
                hikari.setDriverClassName("org.sqlite.JDBC");
                hikari.setJdbcUrl("jdbc:sqlite:" + dbFile.getAbsolutePath());
                hikari.setMaximumPoolSize(1);
                hikari.setMinimumIdle(1);
            }
            default -> {
                File dbFile = new File(plugin.getDataFolder(), "database");
                hikari.setDriverClassName("org.h2.Driver");
                hikari.setJdbcUrl("jdbc:h2:file:" + dbFile.getAbsolutePath() + ";MODE=MySQL");
            }
        }

        try {
            this.dataSource = new HikariDataSource(hikari);
            createTables();
            return true;
        } catch (Exception e) {
            plugin.getLogger().severe("Database init failed: " + e.getMessage());
            e.printStackTrace();
            return false;
        }
    }

    private void createTables() throws SQLException {
        String autoInc = dbType.equals("sqlite") ? "INTEGER PRIMARY KEY AUTOINCREMENT" : "INT AUTO_INCREMENT PRIMARY KEY";
        String charset = dbType.equals("mysql") ? " CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci" : "";
        try (Connection conn = dataSource.getConnection(); Statement st = conn.createStatement()) {
            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS %spunishments (
                    id %s,
                    target_uuid VARCHAR(36),
                    target_name VARCHAR(32) NOT NULL,
                    target_ip VARCHAR(64),
                    actor_uuid VARCHAR(36),
                    actor_name VARCHAR(32) NOT NULL,
                    type VARCHAR(16) NOT NULL,
                    reason TEXT NOT NULL,
                    server VARCHAR(64) NOT NULL,
                    created_at BIGINT NOT NULL,
                    expires_at BIGINT NOT NULL,
                    active TINYINT NOT NULL DEFAULT 1,
                    removed_by VARCHAR(32),
                    removed_reason TEXT,
                    removed_at BIGINT NOT NULL DEFAULT 0,
                    silent TINYINT NOT NULL DEFAULT 0
                )%s
            """.formatted(prefix, autoInc, charset));

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS %sreports (
                    id %s,
                    reporter_uuid VARCHAR(36) NOT NULL,
                    reporter_name VARCHAR(32) NOT NULL,
                    target_uuid VARCHAR(36) NOT NULL,
                    target_name VARCHAR(32) NOT NULL,
                    reason TEXT NOT NULL,
                    server VARCHAR(64) NOT NULL,
                    status VARCHAR(16) NOT NULL,
                    claimed_by VARCHAR(32),
                    created_at BIGINT NOT NULL
                )%s
            """.formatted(prefix, autoInc, charset));

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS %sstaff_notes (
                    id %s,
                    target_uuid VARCHAR(36) NOT NULL,
                    target_name VARCHAR(32) NOT NULL,
                    author_name VARCHAR(32) NOT NULL,
                    note TEXT NOT NULL,
                    created_at BIGINT NOT NULL
                )%s
            """.formatted(prefix, autoInc, charset));

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS %salts_ips (
                    uuid VARCHAR(36) PRIMARY KEY,
                    last_name VARCHAR(32) NOT NULL,
                    ip VARCHAR(64) NOT NULL,
                    last_seen BIGINT NOT NULL
                )%s
            """.formatted(prefix, charset));

            st.executeUpdate("""
                CREATE TABLE IF NOT EXISTS %sstaff_sessions (
                    uuid VARCHAR(36) PRIMARY KEY,
                    inv_data TEXT NOT NULL,
                    gamemode VARCHAR(16) NOT NULL,
                    saved_at BIGINT NOT NULL
                )%s
            """.formatted(prefix, charset));
        }
    }

    public CompletableFuture<Integer> insertPunishment(Punishment p) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "INSERT INTO " + prefix + "punishments (target_uuid, target_name, target_ip, actor_uuid, actor_name, type, reason, server, created_at, expires_at, active, silent) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, p.getTargetUuid() != null ? p.getTargetUuid().toString() : null);
                ps.setString(2, p.getTargetName());
                ps.setString(3, p.getTargetIp());
                ps.setString(4, p.getActorUuid() != null ? p.getActorUuid().toString() : null);
                ps.setString(5, p.getActorName());
                ps.setString(6, p.getType().name());
                ps.setString(7, p.getReason());
                ps.setString(8, p.getServer());
                ps.setLong(9, p.getCreatedAt());
                ps.setLong(10, p.getExpiresAt());
                ps.setInt(11, p.isActive() ? 1 : 0);
                ps.setInt(12, p.isSilent() ? 1 : 0);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        int id = keys.getInt(1);
                        p.setId(id);
                        return id;
                    }
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to insert punishment: " + e.getMessage());
            }
            return -1;
        }, writeExecutor);
    }

    public List<Punishment> loadActivePunishments() {
        List<Punishment> list = new ArrayList<>();
        String sql = "SELECT * FROM " + prefix + "punishments WHERE active = 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                try {
                    list.add(mapPunishment(rs));
                } catch (Exception ignored) {}
            }
        } catch (SQLException e) {
            plugin.getLogger().severe("Failed to load active punishments: " + e.getMessage());
        }
        return list;
    }

    public CompletableFuture<List<Punishment>> loadHistory(UUID targetUuid, String targetName) {
        return CompletableFuture.supplyAsync(() -> {
            List<Punishment> list = new ArrayList<>();
            String sql = "SELECT * FROM " + prefix + "punishments WHERE target_uuid = ? OR LOWER(target_name) = LOWER(?) ORDER BY created_at DESC LIMIT 100";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, targetUuid != null ? targetUuid.toString() : "");
                ps.setString(2, targetName != null ? targetName : "");
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(mapPunishment(rs));
                }
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to load punishment history: " + e.getMessage());
            }
            return list;
        });
    }

    public CompletableFuture<Void> revokePunishment(int id, String removedBy, String removedReason, long removedAt) {
        return CompletableFuture.runAsync(() -> {
            if (id <= 0) return;
            String sql = "UPDATE " + prefix + "punishments SET active = 0, removed_by = ?, removed_reason = ?, removed_at = ? WHERE id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, removedBy);
                ps.setString(2, removedReason);
                ps.setLong(3, removedAt);
                ps.setInt(4, id);
                ps.executeUpdate();
            } catch (SQLException e) {
                plugin.getLogger().severe("Failed to revoke punishment: " + e.getMessage());
            }
        }, writeExecutor);
    }

    public int rollbackByStaff(String staffName, long sinceEpochMs) {
        String sql = "UPDATE " + prefix + "punishments SET active = 0, removed_by = 'ROLLBACK', removed_reason = 'Staff Rollback', removed_at = ? WHERE LOWER(actor_name) = LOWER(?) AND created_at >= ? AND active = 1";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setLong(1, System.currentTimeMillis());
            ps.setString(2, staffName);
            ps.setLong(3, sinceEpochMs);
            return ps.executeUpdate();
        } catch (SQLException e) {
            return 0;
        }
    }

    private Punishment mapPunishment(ResultSet rs) throws SQLException {
        String tUuid = rs.getString("target_uuid");
        String aUuid = rs.getString("actor_uuid");
        return new Punishment(
                rs.getInt("id"),
                tUuid != null && !tUuid.isBlank() ? UUID.fromString(tUuid) : null,
                rs.getString("target_name"),
                rs.getString("target_ip"),
                aUuid != null && !aUuid.isBlank() ? UUID.fromString(aUuid) : null,
                rs.getString("actor_name"),
                Punishment.Type.valueOf(rs.getString("type")),
                rs.getString("reason"),
                rs.getString("server"),
                rs.getLong("created_at"),
                rs.getLong("expires_at"),
                rs.getInt("active") == 1,
                rs.getString("removed_by"),
                rs.getString("removed_reason"),
                rs.getLong("removed_at"),
                rs.getInt("silent") == 1
        );
    }

    public CompletableFuture<Integer> insertReport(Report r) {
        return CompletableFuture.supplyAsync(() -> {
            String sql = "INSERT INTO " + prefix + "reports (reporter_uuid, reporter_name, target_uuid, target_name, reason, server, status, claimed_by, created_at) VALUES (?,?,?,?,?,?,?,?,?)";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, r.getReporterUuid().toString());
                ps.setString(2, r.getReporterName());
                ps.setString(3, r.getTargetUuid().toString());
                ps.setString(4, r.getTargetName());
                ps.setString(5, r.getReason());
                ps.setString(6, r.getServer());
                ps.setString(7, r.getStatus().name());
                ps.setString(8, r.getClaimedBy());
                ps.setLong(9, r.getCreatedAt());
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        int id = keys.getInt(1);
                        r.setId(id);
                        return id;
                    }
                }
            } catch (SQLException ignored) {}
            return -1;
        }, writeExecutor);
    }

    public List<Report> loadOpenReports() {
        List<Report> list = new ArrayList<>();
        String sql = "SELECT * FROM " + prefix + "reports WHERE status <> 'RESOLVED' ORDER BY created_at DESC";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(new Report(
                        rs.getInt("id"),
                        UUID.fromString(rs.getString("reporter_uuid")),
                        rs.getString("reporter_name"),
                        UUID.fromString(rs.getString("target_uuid")),
                        rs.getString("target_name"),
                        rs.getString("reason"),
                        rs.getString("server"),
                        Report.Status.valueOf(rs.getString("status")),
                        rs.getString("claimed_by"),
                        rs.getLong("created_at")
                ));
            }
        } catch (SQLException ignored) {}
        return list;
    }

    public void updateReportStatus(int id, Report.Status status, String claimedBy) {
        writeExecutor.execute(() -> {
            String sql = "UPDATE " + prefix + "reports SET status = ?, claimed_by = ? WHERE id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, status.name());
                ps.setString(2, claimedBy);
                ps.setInt(3, id);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    public void insertNote(UUID targetUuid, String targetName, String authorName, String note) {
        writeExecutor.execute(() -> {
            String sql = "INSERT INTO " + prefix + "staff_notes (target_uuid, target_name, author_name, note, created_at) VALUES (?,?,?,?,?)";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, targetUuid.toString());
                ps.setString(2, targetName);
                ps.setString(3, authorName);
                ps.setString(4, note);
                ps.setLong(5, System.currentTimeMillis());
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    public CompletableFuture<List<StaffNote>> loadNotes(UUID targetUuid) {
        return CompletableFuture.supplyAsync(() -> {
            List<StaffNote> notes = new ArrayList<>();
            String sql = "SELECT * FROM " + prefix + "staff_notes WHERE target_uuid = ? ORDER BY created_at DESC";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, targetUuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        notes.add(new StaffNote(rs.getInt("id"), UUID.fromString(rs.getString("target_uuid")),
                                rs.getString("target_name"), rs.getString("author_name"),
                                rs.getString("note"), rs.getLong("created_at")));
                    }
                }
            } catch (SQLException ignored) {}
            return notes;
        });
    }

    public void deleteNote(int noteId) {
        writeExecutor.execute(() -> {
            String sql = "DELETE FROM " + prefix + "staff_notes WHERE id = ?";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, noteId);
                ps.executeUpdate();
            } catch (SQLException ignored) {}
        });
    }

    public void recordPlayerIp(UUID uuid, String name, String ip) {
        writeExecutor.execute(() -> {
            String upd = "UPDATE " + prefix + "alts_ips SET last_name=?, ip=?, last_seen=? WHERE uuid=?";
            String ins = "INSERT INTO " + prefix + "alts_ips (uuid, last_name, ip, last_seen) VALUES (?,?,?,?)";
            try (Connection conn = dataSource.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement(upd)) {
                    ps.setString(1, name);
                    ps.setString(2, ip);
                    ps.setLong(3, System.currentTimeMillis());
                    ps.setString(4, uuid.toString());
                    if (ps.executeUpdate() > 0) return;
                }
                try (PreparedStatement ps = conn.prepareStatement(ins)) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, name);
                    ps.setString(3, ip);
                    ps.setLong(4, System.currentTimeMillis());
                    ps.executeUpdate();
                }
            } catch (SQLException ignored) {}
        });
    }

    public CompletableFuture<List<AltAccount>> findAlts(UUID targetUuid, String targetName) {
        return CompletableFuture.supplyAsync(() -> {
            List<AltAccount> alts = new ArrayList<>();
            String findIpSql = "SELECT ip FROM " + prefix + "alts_ips WHERE uuid = ? OR LOWER(last_name) = LOWER(?) LIMIT 1";
            try (Connection conn = dataSource.getConnection();
                 PreparedStatement ps = conn.prepareStatement(findIpSql)) {
                ps.setString(1, targetUuid != null ? targetUuid.toString() : "");
                ps.setString(2, targetName != null ? targetName : "");
                String ip = null;
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) ip = rs.getString("ip");
                }
                if (ip == null) return alts;

                try (PreparedStatement ps2 = conn.prepareStatement("SELECT * FROM " + prefix + "alts_ips WHERE ip = ? ORDER BY last_seen DESC")) {
                    ps2.setString(1, ip);
                    try (ResultSet rs2 = ps2.executeQuery()) {
                        while (rs2.next()) {
                            alts.add(new AltAccount(UUID.fromString(rs2.getString("uuid")),
                                    rs2.getString("last_name"), rs2.getString("ip"), rs2.getLong("last_seen")));
                        }
                    }
                }
            } catch (SQLException ignored) {}
            return alts;
        });
    }

    public String getPlayerLastIp(UUID uuid) {
        String sql = "SELECT ip FROM " + prefix + "alts_ips WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return rs.getString("ip");
            }
        } catch (SQLException ignored) {}
        return null;
    }

    public void saveStaffSession(UUID uuid, String invBase64, String gamemode) {
        writeExecutor.execute(() -> {
            String upd = "UPDATE " + prefix + "staff_sessions SET inv_data=?, gamemode=?, saved_at=? WHERE uuid=?";
            String ins = "INSERT INTO " + prefix + "staff_sessions (uuid, inv_data, gamemode, saved_at) VALUES (?,?,?,?)";
            try (Connection conn = dataSource.getConnection()) {
                try (PreparedStatement ps = conn.prepareStatement(upd)) {
                    ps.setString(1, invBase64);
                    ps.setString(2, gamemode);
                    ps.setLong(3, System.currentTimeMillis());
                    ps.setString(4, uuid.toString());
                    if (ps.executeUpdate() > 0) return;
                }
                try (PreparedStatement ps = conn.prepareStatement(ins)) {
                    ps.setString(1, uuid.toString());
                    ps.setString(2, invBase64);
                    ps.setString(3, gamemode);
                    ps.setLong(4, System.currentTimeMillis());
                    ps.executeUpdate();
                }
            } catch (SQLException ignored) {}
        });
    }

    public String[] popStaffSession(UUID uuid) {
        String sel = "SELECT inv_data, gamemode FROM " + prefix + "staff_sessions WHERE uuid = ?";
        String del = "DELETE FROM " + prefix + "staff_sessions WHERE uuid = ?";
        try (Connection conn = dataSource.getConnection()) {
            String[] res = null;
            try (PreparedStatement ps = conn.prepareStatement(sel)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        res = new String[]{rs.getString("inv_data"), rs.getString("gamemode")};
                    }
                }
            }
            if (res != null) {
                try (PreparedStatement ps = conn.prepareStatement(del)) {
                    ps.setString(1, uuid.toString());
                    ps.executeUpdate();
                }
            }
            return res;
        } catch (SQLException ignored) {}
        return null;
    }

    public void shutdown() {
        writeExecutor.shutdown();
        try {
            if (!writeExecutor.awaitTermination(15, TimeUnit.SECONDS)) {
                writeExecutor.shutdownNow();
            }
        } catch (InterruptedException e) {
            writeExecutor.shutdownNow();
            Thread.currentThread().interrupt();
        }
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
        }
    }
}
