package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.email.EmailOutbox;
import com.project.quizmasterbackend.email.EmailStatus;

import java.time.Instant;

/** Platform admin list row. Never includes the email bodies. */
public record EmailView(Long id, Long organisationId, String template, String toAddress, String toName, String subject,
                        EmailStatus status, int attempts, Instant nextAttemptAt, String lastError, String providerUsed,
                        String providerMessageId, Instant createdAt, Instant sentAt) {

    public static EmailView from(EmailOutbox e) {
        return new EmailView(e.getId(), e.getOrganisationId(), e.getTemplate(), e.getToAddress(), e.getToName(), e.getSubject(),
                e.getStatus(), e.getAttempts(), e.getNextAttemptAt(), e.getLastError(), e.getProviderUsed(),
                e.getProviderMessageId(), e.getCreatedAt(), e.getSentAt());
    }
}
