package dev.jxstaff.model;

import java.util.UUID;

public class Report {

    public enum Status {
        OPEN, CLAIMED, RESOLVED
    }

    private int id;
    private final UUID reporterUuid;
    private final String reporterName;
    private final UUID targetUuid;
    private final String targetName;
    private final String reason;
    private final String server;
    private volatile Status status;
    private volatile String claimedBy;
    private final long createdAt;

    public Report(int id, UUID reporterUuid, String reporterName, UUID targetUuid, String targetName,
                  String reason, String server, Status status, String claimedBy, long createdAt) {
        this.id = id;
        this.reporterUuid = reporterUuid;
        this.reporterName = reporterName;
        this.targetUuid = targetUuid;
        this.targetName = targetName;
        this.reason = reason;
        this.server = server;
        this.status = status;
        this.claimedBy = claimedBy;
        this.createdAt = createdAt;
    }

    public int getId() { return id; }
    public void setId(int id) { this.id = id; }
    public UUID getReporterUuid() { return reporterUuid; }
    public String getReporterName() { return reporterName; }
    public UUID getTargetUuid() { return targetUuid; }
    public String getTargetName() { return targetName; }
    public String getReason() { return reason; }
    public String getServer() { return server; }
    public Status getStatus() { return status; }
    public void setStatus(Status status) { this.status = status; }
    public String getClaimedBy() { return claimedBy; }
    public void setClaimedBy(String claimedBy) { this.claimedBy = claimedBy; }
    public long getCreatedAt() { return createdAt; }
}
