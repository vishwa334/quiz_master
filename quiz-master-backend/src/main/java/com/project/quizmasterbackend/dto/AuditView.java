package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.AuditLog;

import java.time.Instant;

public record AuditView(Long id, Instant at, Long actorUserId, Long organisationId, String action,
                        String targetType, Long targetId, String details) {

    public static AuditView from(AuditLog a) {
        return new AuditView(a.getId(), a.getAt(), a.getActorUserId(), a.getOrganisationId(), a.getAction(),
                a.getTargetType(), a.getTargetId(), a.getDetails());
    }
}
