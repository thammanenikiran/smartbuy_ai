package com.smartbuy.dto.response;

import com.smartbuy.entity.AuditLog;

public record AuditLogResponse(
        Long id,
        String actorEmail,
        String action,
        String entityName,
        String entityId,
        String details,
        String timestamp
) {
    public static AuditLogResponse fromEntity(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getActorEmail(),
                log.getAction(),
                log.getEntityName(),
                log.getEntityId(),
                log.getDetails(),
                log.getTimestamp().toString()
        );
    }
}
