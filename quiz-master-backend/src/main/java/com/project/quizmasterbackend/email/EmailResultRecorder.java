package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.regex.Pattern;

/** Records what happened to a send in its own short transaction (never inside the sending call). */
@Component
public class EmailResultRecorder {

    private static final Logger log = LoggerFactory.getLogger(EmailResultRecorder.class);
    static final int MAX_ERROR = 500;
    /** Templates whose body holds a one-time link; their stored text is replaced once the email is SENT. */
    static final java.util.Set<String> SENSITIVE_TEMPLATES = java.util.Set.of("password-reset", "email-verify");
    static final String REDACTED = "[Removed after sending: this email held a one-time link.]";
    private static final Pattern SECRET_LIKE = Pattern.compile("(?i)(bearer|basic)\\s+[A-Za-z0-9._~+/=-]+|(api[_-]?key|password|token|secret)\\s*[=:]\\s*\\S+");

    private final EmailOutboxRepository outbox;
    private final EmailAttemptRepository attempts;

    public EmailResultRecorder(EmailOutboxRepository outbox, EmailAttemptRepository attempts) {
        this.outbox = outbox;
        this.attempts = attempts;
    }

    /**
     * SENDING -> SENT, RETRYING (backoff) or FAILED (permanent error or the 5th attempt), plus one email_attempt row.
     * A row that is no longer SENDING (for example recovered after a crash) is left alone.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public EmailStatus record(ClaimedEmail email, String provider, Instant startedAt, SendResult result) {
        EmailOutbox row = outbox.findForUpdate(email.id()).orElse(null);
        if (row == null || row.getStatus() != EmailStatus.SENDING) {
            log.warn("Email {} is no longer SENDING; result of attempt {} ignored", email.id(), email.attemptNo());
            return row == null ? null : row.getStatus();
        }
        Instant now = Instant.now();
        String error = result.ok() ? null : safeError(result.error());

        EmailAttempt a = new EmailAttempt();
        a.setOutboxId(row.getId());
        a.setAttemptNo(email.attemptNo());
        a.setProvider(provider);
        a.setStartedAt(startedAt);
        a.setFinishedAt(now);
        a.setOutcome(result.outcome());
        a.setError(error);
        attempts.save(a);

        row.setProviderUsed(provider);
        row.setClaimedAt(null);
        if (result.ok()) {
            row.moveTo(EmailStatus.SENT);
            row.setSentAt(now);
            row.setProviderMessageId(truncate(result.messageId(), 200));
            row.setLastError(null);
            // A one-time link (reset, verify) must not stay readable in the database once it has been delivered.
            if (SENSITIVE_TEMPLATES.contains(row.getTemplate())) {
                row.setBodyText(REDACTED);
                row.setBodyHtml(REDACTED);
            }
        } else if (!result.retryable() || row.getAttempts() >= Backoff.MAX_ATTEMPTS) {
            row.moveTo(EmailStatus.FAILED);
            row.setLastError(error);
        } else {
            row.moveTo(EmailStatus.RETRYING);
            row.setLastError(error);
            row.setNextAttemptAt(now.plus(Backoff.afterAttempt(row.getAttempts())));
        }
        return row.getStatus();
    }

    /** The daily limit stopped this send: back to RETRYING at a later time, and the attempt does not count. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void defer(ClaimedEmail email, Instant until, String reason) {
        EmailOutbox row = outbox.findForUpdate(email.id()).orElse(null);
        if (row == null || row.getStatus() != EmailStatus.SENDING) return;
        row.moveTo(EmailStatus.RETRYING);
        row.setAttempts(Math.max(0, row.getAttempts() - 1));
        row.setNextAttemptAt(until);
        row.setClaimedAt(null);
        row.setLastError(safeError(reason));
    }

    static String safeError(String error) {
        if (error == null || error.isBlank()) return "Unknown error";
        return truncate(SECRET_LIKE.matcher(error).replaceAll("[redacted]").replaceAll("[\\r\\n]+", " "), MAX_ERROR);
    }

    private static String truncate(String s, int max) {
        return s == null || s.length() <= max ? s : s.substring(0, max);
    }
}
