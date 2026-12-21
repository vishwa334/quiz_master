package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.ContactMessage;
import com.project.quizmasterbackend.models.ContactStatus;

import java.time.Instant;

/** A contact message for the platform admin. */
public record ContactMessageView(Long id, String name, String email, String subject, String message, ContactStatus status, Instant createdAt,
                                 String ip, Long statusChangedBy, Instant statusChangedAt) {

    public static ContactMessageView from(ContactMessage m) {
        return new ContactMessageView(m.getId(), m.getName(), m.getEmail(), m.getSubject(), m.getMessage(), m.getStatus(), m.getCreatedAt(),
                m.getIp(), m.getStatusChangedBy(), m.getStatusChangedAt());
    }
}
