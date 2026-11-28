package dev.jxstaff.model;

import java.util.UUID;

public record StaffNote(
        int id,
        UUID targetUuid,
        String targetName,
        String authorName,
        String note,
        long createdAt
) {}
