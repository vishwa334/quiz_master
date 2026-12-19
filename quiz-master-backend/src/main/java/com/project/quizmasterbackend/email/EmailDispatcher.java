package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * One dispatch run: recover stuck rows, claim due rows (short transaction), send each outside any transaction, record
 * each result (new transaction). Attempts 1-2 use the primary provider, 3-5 the backup when one is configured. A
 * provider over its daily limit is replaced by the other one if possible, otherwise the email waits for the next UTC day.
 * Not annotated @Transactional on purpose.
 */
@Component
public class EmailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);

    private final EmailClaimer claimer;
    private final EmailResultRecorder recorder;
    private final ProviderRegistry registry;
    private final EmailAttemptRepository attempts;
    private final MailProperties properties;
    private final AttachmentRenderer renderer;
    private MailIdentity identity;

    /** Attachments over this size in total are left off (the email still carries the link): 5 MB. */
    public static final int MAX_ATTACHMENT_BYTES = 5 * 1024 * 1024;

    @Autowired
    public EmailDispatcher(EmailClaimer claimer, EmailResultRecorder recorder, ProviderRegistry registry,
                           EmailAttemptRepository attempts, MailProperties properties, AttachmentRenderer renderer) {
        this.claimer = claimer;
        this.recorder = recorder;
        this.registry = registry;
        this.attempts = attempts;
        this.properties = properties;
        this.renderer = renderer;
    }

    public EmailDispatcher(EmailClaimer claimer, EmailResultRecorder recorder, ProviderRegistry registry,
                           EmailAttemptRepository attempts, MailProperties properties) {
        this(claimer, recorder, registry, attempts, properties, AttachmentRenderer.NONE);
    }

    /** The sender the platform admin saved on the settings screen; without it (tests that build the dispatcher by hand) the app.mail settings apply. */
    @Autowired(required = false)
    public void setIdentity(MailIdentity identity) {
        this.identity = identity;
    }

    /** @return how many emails were claimed in this run */
    public int runOnce() {
        Instant now = Instant.now();
        int batch = Math.max(1, properties.getBatchSize());
        claimer.recoverStuck(now, batch);
        List<ClaimedEmail> claimed = claimer.claim(batch, now);
        Map<String, Long> sentToday = new HashMap<>();
        for (ClaimedEmail email : claimed) {
            try {
                dispatch(email, sentToday);
            } catch (RuntimeException e) {
                // Recording itself failed; the row stays SENDING and crash recovery will return it.
                log.error("Could not record the result of email {}: {}", email.id(), e.getClass().getSimpleName());
            }
        }
        return claimed.size();
    }

    private void dispatch(ClaimedEmail email, Map<String, Long> sentToday) {
        EmailProvider provider = registry.forAttempt(email.attemptNo());
        if (capped(provider, sentToday)) {
            Optional<EmailProvider> other = registry.alternativeTo(provider).filter(p -> !capped(p, sentToday));
            if (other.isEmpty()) {
                Instant tomorrow = LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
                recorder.defer(email, tomorrow, "Daily limit reached for " + provider.name() + "; waiting for the next day");
                return;
            }
            provider = other.get();
        }
        Instant started = Instant.now();
        SendResult result;
        try {
            result = provider.send(new OutgoingEmail(email.id(), identity == null ? properties.getFrom() : identity.fromAddress(),
                    identity == null ? properties.getFromName() : identity.fromName(),
                    email.toAddress(), email.toName(), email.subject(), email.bodyText(), email.bodyHtml(), build(email)));
        } catch (RuntimeException e) {
            // Only the class name: exception messages can carry addresses or credentials.
            result = SendResult.retryable("Unexpected provider error: " + e.getClass().getSimpleName());
        }
        recorder.record(email, provider.name(), started, result);
        if (result.ok()) sentToday.merge(provider.name(), 1L, Long::sum);
        else log.info("Email {} attempt {} via {}: {}", email.id(), email.attemptNo(), provider.name(), result.outcome());
    }

    /** The PDFs of this email, built now (one email at a time keeps memory flat). One that cannot be built, or would pass 5 MB in total, is left off. */
    private List<OutgoingEmail.Attachment> build(ClaimedEmail email) {
        if (email.attachments().isEmpty()) return List.of();
        List<OutgoingEmail.Attachment> out = new ArrayList<>(email.attachments().size());
        long total = 0;
        for (EmailAttachmentRef ref : email.attachments()) {
            try {
                Optional<OutgoingEmail.Attachment> built = renderer.render(ref);
                if (built.isEmpty()) continue;
                int size = built.get().content().length;
                if (total + size > MAX_ATTACHMENT_BYTES) {
                    log.warn("Email {}: attachment {} left off (over {} bytes in total)", email.id(), ref.kind(), MAX_ATTACHMENT_BYTES);
                    continue;
                }
                total += size;
                out.add(built.get());
            } catch (RuntimeException e) {
                log.warn("Email {}: attachment {} could not be built: {}", email.id(), ref.kind(), e.getClass().getSimpleName());
            }
        }
        return out;
    }

    private boolean capped(EmailProvider provider, Map<String, Long> sentToday) {
        int limit = properties.dailyLimitFor(provider.type());
        if (limit <= 0) return false;
        long sent = sentToday.computeIfAbsent(provider.name(), n -> attempts.countSuccessSince(n, startOfTodayUtc()));
        return sent >= limit;
    }

    /** Start of the current UTC day (the daily limits count from here). */
    public static Instant startOfTodayUtc() {
        return LocalDate.now(ZoneOffset.UTC).atStartOfDay().toInstant(ZoneOffset.UTC);
    }
}
