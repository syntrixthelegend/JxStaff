package dev.jxstaff.model;

import java.util.UUID;

public class Punishment {

    public enum Type {
        BAN, IPBAN, MUTE, IPMUTE, KICK, WARN
    }

    private int id;
    private final UUID targetUuid;
    private final String targetName;
    private final String targetIp;
    private final UUID actorUuid;
    private final String actorName;
    private final Type type;
    private final String reason;
    private final String server;
    private final long createdAt;
    private final long expiresAt;
    private volatile boolean active;
    private volatile String removedBy;
    private volatile String removedReason;
    private volatile long removedAt;
    private final boolean silent;

    public Punishment(int id, UUID targetUuid, String targetName, String targetIp,
                      UUID actorUuid, String actorName, Type type, String reason,
                      String server, long createdAt, long expiresAt, boolean active,
                      String removedBy, String removedReason, long removedAt, boolean silent) {
        this.id = id;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.targetIp = targetIp;
        this.actorUuid = actorUuid;
        this.actorName = actorName;
        this.type = type;
        this.reason = reason;
        this.server = server;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
        this.active = active;
        this.removedBy = removedBy;
        this.removedReason = removedReason;
        this.removedAt = removedAt;
        this.silent = silent;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public UUID getTargetUuid() { return targetUuid; }
    public String getTargetName() { return targetName; }
    public String getTargetIp() { return targetIp; }
    public UUID getActorUuid() { return actorUuid; }
    public String getActorName() { return actorName; }
    public Type getType() { return type; }
    public String getReason() { return reason; }
    public String getServer() { return server; }
    public long getCreatedAt() { return createdAt; }
    public long getExpiresAt() { return expiresAt; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
    public String getRemovedBy() { return removedBy; }
    public void setRemovedBy(String removedBy) { this.removedBy = removedBy; }
    public String getRemovedReason() { return removedReason; }
    public void setRemovedReason(String removedReason) { this.removedReason = removedReason; }
    public long getRemovedAt() { return removedAt; }
    public void setRemovedAt(long removedAt) { this.removedAt = removedAt; }
    public boolean isSilent() { return silent; }

    public boolean isPermanent() { return expiresAt <= 0; }
    public boolean isExpired(long now) { return !isPermanent() && now >= expiresAt; }
    public boolean isCurrentlyActive(long now) { return active && !isExpired(now); }
}
