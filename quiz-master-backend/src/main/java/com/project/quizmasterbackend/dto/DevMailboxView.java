package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.email.DevMailboxMessage;

import java.time.Instant;

public record DevMailboxView(Long id, Long outboxId, String toAddress, String toName, String fromAddress, String subject,
                             Instant createdAt) {

    public static DevMailboxView from(DevMailboxMessage m) {
        return new DevMailboxView(m.getId(), m.getOutboxId(), m.getToAddress(), m.getToName(), m.getFromAddress(),
                m.getSubject(), m.getCreatedAt());
    }
}
