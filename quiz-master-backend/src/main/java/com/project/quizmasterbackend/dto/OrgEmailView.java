package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.email.EmailOutbox;
import com.project.quizmasterbackend.email.EmailStatus;

import java.time.Instant;

/** What a college admin sees of its own emails: recipient and status only (no bodies, no provider details or errors). */
public record OrgEmailView(Long id, String template, String toAddress, String toName, String subject,
                           EmailStatus status, Instant createdAt, Instant sentAt) {

    public static OrgEmailView from(EmailOutbox e) {
        return new OrgEmailView(e.getId(), e.getTemplate(), e.getToAddress(), e.getToName(), e.getSubject(),
                e.getStatus(), e.getCreatedAt(), e.getSentAt());
    }
}
