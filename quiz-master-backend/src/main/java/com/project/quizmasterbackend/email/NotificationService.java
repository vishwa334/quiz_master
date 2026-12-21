package com.project.quizmasterbackend.email;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Set;

/**
 * Queues the non-critical emails (assigned, scheduled, reminder, cancelled, receipt) after checking the recipient's settings: an email
 * the recipient switched off is not sent but is kept in the outbox as SKIPPED_PREFERENCE, so the admin log shows it. Critical emails
 * do not come here; they go straight to {@link EmailService#queue}.
 */
@Service
public class NotificationService {

    static final String SKIP_REASON = "Recipient turned this notification off";

    private final EmailService emails;
    private final NotificationPreferences preferences;

    public NotificationService(EmailService emails, NotificationPreferences preferences) {
        this.emails = emails;
        this.preferences = preferences;
    }

    /** @return the outbox id (of the queued or the skipped row) */
    @Transactional
    public long send(NotificationCategory category, long userId, EmailRequest request) {
        return send(category, preferences.isEnabled(userId, category), request);
    }

    /** For loops over a page of users: {@code disabled} comes from {@link #disabledAmong} (one query for the page). */
    @Transactional
    public long send(NotificationCategory category, long userId, Set<Long> disabled, EmailRequest request) {
        return send(category, !disabled.contains(userId), request);
    }

    public Set<Long> disabledAmong(NotificationCategory category, Collection<Long> userIds) {
        return preferences.disabledAmong(category, userIds);
    }

    private long send(NotificationCategory category, boolean enabled, EmailRequest request) {
        if (category.critical() || enabled) return emails.queue(request);
        return emails.queueSkipped(request, SKIP_REASON);
    }
}
