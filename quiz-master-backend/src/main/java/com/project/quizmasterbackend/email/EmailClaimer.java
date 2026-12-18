package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Short transactions around the outbox: claim due rows (FOR UPDATE SKIP LOCKED, mark SENDING, commit) and return rows
 * left in SENDING by a crash to RETRYING. Sending itself happens after the commit, outside any transaction.
 */
@Component
public class EmailClaimer {

    private static final Logger log = LoggerFactory.getLogger(EmailClaimer.class);

    /** A row in SENDING for longer than this is assumed to belong to a crashed worker. */
    public static final Duration STUCK_AFTER = Duration.ofMinutes(10);

    private final EmailOutboxRepository outbox;

    public EmailClaimer(EmailOutboxRepository outbox) {
        this.outbox = outbox;
    }

    /** QUEUED/RETRYING and due -> SENDING, attempts + 1. No row is returned to two callers at the same time. */
    @Transactional
    public List<ClaimedEmail> claim(int batchSize, Instant now) {
        List<EmailOutbox> rows = outbox.claimDue(now, batchSize);
        List<ClaimedEmail> claimed = new ArrayList<>(rows.size());
        for (EmailOutbox row : rows) {
            row.moveTo(EmailStatus.SENDING);
            row.setAttempts(row.getAttempts() + 1);
            row.setClaimedAt(now);
            claimed.add(new ClaimedEmail(row.getId(), row.getAttempts(), row.getToAddress(), row.getToName(),
                    row.getSubject(), row.getBodyText(), row.getBodyHtml(), now));
        }
        return claimed;
    }

    /** SENDING for more than 10 minutes -> RETRYING (due now), or FAILED when it already used its 5 attempts. */
    @Transactional
    public int recoverStuck(Instant now, int batchSize) {
        List<EmailOutbox> rows = outbox.lockStuck(now.minus(STUCK_AFTER), batchSize);
        for (EmailOutbox row : rows) {
            if (row.getAttempts() >= Backoff.MAX_ATTEMPTS) {
                row.moveTo(EmailStatus.FAILED);
                row.setLastError("Sending did not finish (worker stopped) after the last attempt");
            } else {
                row.moveTo(EmailStatus.RETRYING);
                row.setLastError("Sending did not finish (worker stopped); will retry");
                row.setNextAttemptAt(now);
            }
            row.setClaimedAt(null);
        }
        if (!rows.isEmpty()) log.warn("Recovered {} email(s) stuck in SENDING", rows.size());
        return rows.size();
    }
}
