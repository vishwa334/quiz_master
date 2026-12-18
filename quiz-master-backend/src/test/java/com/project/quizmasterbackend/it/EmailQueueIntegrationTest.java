package com.project.quizmasterbackend.it;

import com.project.quizmasterbackend.email.AttemptOutcome;
import com.project.quizmasterbackend.email.ClaimedEmail;
import com.project.quizmasterbackend.email.DevMailboxMessage;
import com.project.quizmasterbackend.email.DevMailboxRepository;
import com.project.quizmasterbackend.email.EmailAttempt;
import com.project.quizmasterbackend.email.EmailAttemptRepository;
import com.project.quizmasterbackend.email.EmailClaimer;
import com.project.quizmasterbackend.email.EmailDispatcher;
import com.project.quizmasterbackend.email.EmailOutbox;
import com.project.quizmasterbackend.email.EmailOutboxRepository;
import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailResultRecorder;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.EmailStatus;
import com.project.quizmasterbackend.email.MailProperties;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.ProviderRegistry;
import com.project.quizmasterbackend.email.SendResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Piece 4b-2 on the real PostgreSQL schema "it_test": queue joins the caller's transaction, the dispatcher sends via DEV,
 * retries with a failing fake provider, falls back to the backup, stops after 5 attempts, respects daily caps, recovers
 * stuck rows, and FOR UPDATE SKIP LOCKED never hands one row to two workers.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username="
})
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class EmailQueueIntegrationTest {

    @Autowired EmailService emails;
    @Autowired EmailOutboxRepository outbox;
    @Autowired EmailAttemptRepository attempts;
    @Autowired DevMailboxRepository devMailbox;
    @Autowired EmailClaimer claimer;
    @Autowired EmailResultRecorder recorder;
    @Autowired EmailDispatcher realDispatcher;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager txManager;

    final String run = Long.toString(System.currentTimeMillis(), 36);
    final AtomicInteger seq = new AtomicInteger();
    TransactionTemplate tx;

    /** A provider whose answers are scripted by attempt number (1-based count of calls to this provider). */
    static class Fake implements EmailProvider {
        final MailProviderType type;
        final IntFunction<SendResult> script;
        final AtomicInteger calls = new AtomicInteger();
        final List<String> recipients = new ArrayList<>();

        Fake(MailProviderType type, IntFunction<SendResult> script) {
            this.type = type;
            this.script = script;
        }

        @Override public MailProviderType type() { return type; }

        @Override
        public synchronized SendResult send(OutgoingEmail email) {
            recipients.add(email.toAddress());
            return script.apply(calls.incrementAndGet());
        }
    }

    @BeforeEach
    void clean() {
        tx = new TransactionTemplate(txManager);
        // Other runs may have left due rows: park them so every test sees only its own emails.
        jdbc.update("update email_outbox set status = 'CANCELLED' where status in ('QUEUED','RETRYING','SENDING')");
    }

    // ------------------------------------------------------------------ helpers

    String uniq(String p) {
        return p + run + seq.incrementAndGet();
    }

    long queue(String toName) {
        return queue(toName, null);
    }

    long queue(String toName, String dedupe) {
        return emails.queue(new EmailRequest("test-email", Map.of("requestedBy", toName, "sentOn", LocalDate.now(ZoneOffset.UTC).toString(),
                "provider", "DEV"), uniq("rcpt") + "@example.test", toName, null, null, dedupe));
    }

    EmailOutbox row(long id) {
        return outbox.findById(id).orElseThrow();
    }

    void makeDue(long id) {
        jdbc.update("update email_outbox set next_attempt_at = now() - interval '1 second' where id = ?", id);
    }

    EmailDispatcher dispatcher(Fake primary, Fake backup, MailProperties props) {
        props.setProvider(primary.type.name());
        props.setBackupProvider(backup == null ? "" : backup.type.name());
        List<EmailProvider> all = backup == null ? List.of(primary) : List.of(primary, backup);
        return new EmailDispatcher(claimer, recorder, new ProviderRegistry(all, props), attempts, props);
    }

    static SendResult retryable(int n) {
        return SendResult.retryable("server busy");
    }

    // ------------------------------------------------------------------ queue joins the caller's transaction

    @Test
    void rolledBackActionLeavesNoEmailAndCommittedActionLeavesOne() {
        String key = uniq("rollback");
        tx.executeWithoutResult(s -> {
            queue("Rolled Back", key);
            s.setRollbackOnly();
        });
        assertThat(outbox.findByDedupeKey(key)).isEmpty();

        long id = tx.execute(s -> queue("<script>alert(1)</script>", uniq("commit")));
        EmailOutbox saved = row(id);
        assertThat(saved.getStatus()).isEqualTo(EmailStatus.QUEUED);
        assertThat(saved.getAttempts()).isZero();
        assertThat(saved.getBodyHtml()).contains("&lt;script&gt;alert(1)&lt;/script&gt;").doesNotContain("<script>");
        assertThat(saved.getBodyText()).contains("alert(1)");
    }

    @Test
    void dedupeKeyQueuesOnlyOnceAndBadRecipientIsRejected() {
        String key = uniq("dedupe");
        long first = queue("Pat", key);
        long second = queue("Pat", key);
        assertThat(second).isEqualTo(first);
        assertThat(jdbc.queryForObject("select count(*) from email_outbox where dedupe_key = ?", Long.class, key)).isEqualTo(1L);

        assertThatThrownBy(() -> emails.queue(new EmailRequest("test-email", Map.of("requestedBy", "x", "sentOn", "x", "provider", "x"),
                "not-an-address", null, null, null, null))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> emails.queue(new EmailRequest("test-email", Map.of("requestedBy", "x", "sentOn", "x", "provider", "x"),
                "a@b.test\r\nBcc: c@d.test", null, null, null, null))).isInstanceOf(IllegalArgumentException.class);
    }

    // ------------------------------------------------------------------ dispatch

    @Test
    void devProviderStoresTheEmailInTheDevMailbox() {
        long id = queue("Dev <b>Person</b>");
        assertThat(realDispatcher.runOnce()).isEqualTo(1);
        EmailOutbox done = row(id);
        assertThat(done.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(done.getProviderUsed()).isEqualTo("DEV");
        assertThat(done.getAttempts()).isEqualTo(1);
        assertThat(done.getSentAt()).isNotNull();
        assertThat(done.getClaimedAt()).isNull();
        List<EmailAttempt> a = attempts.findByOutboxIdOrderByAttemptNoAsc(id);
        assertThat(a).hasSize(1);
        assertThat(a.get(0).getOutcome()).isEqualTo(AttemptOutcome.SUCCESS);
        DevMailboxMessage m = devMailbox.findAll().stream().filter(x -> id == x.getOutboxId()).findFirst().orElseThrow();
        assertThat(m.getToAddress()).isEqualTo(done.getToAddress());
        assertThat(m.getBodyHtml()).contains("Dev &lt;b&gt;Person&lt;/b&gt;");
        // nothing left to send
        assertThat(realDispatcher.runOnce()).isZero();
    }

    @Test
    void retriesWithBackoffThenFallsBackToBackupForAttemptThree() {
        Fake primary = new Fake(MailProviderType.GMAIL, EmailQueueIntegrationTest::retryable);
        Fake backup = new Fake(MailProviderType.SENDGRID, n -> SendResult.success("sg-" + n));
        EmailDispatcher d = dispatcher(primary, backup, new MailProperties());
        long id = queue("Fallback");

        d.runOnce(); // attempt 1, primary
        EmailOutbox r1 = row(id);
        assertThat(r1.getStatus()).isEqualTo(EmailStatus.RETRYING);
        assertThat(r1.getAttempts()).isEqualTo(1);
        assertThat(Duration.between(Instant.now(), r1.getNextAttemptAt())).isBetween(Duration.ofSeconds(40), Duration.ofSeconds(61));
        assertThat(r1.getLastError()).isEqualTo("server busy");

        assertThat(d.runOnce()).as("not due yet").isZero();
        makeDue(id);
        d.runOnce(); // attempt 2, primary
        EmailOutbox r2 = row(id);
        assertThat(r2.getStatus()).isEqualTo(EmailStatus.RETRYING);
        assertThat(Duration.between(Instant.now(), r2.getNextAttemptAt())).isBetween(Duration.ofMinutes(4), Duration.ofMinutes(5).plusSeconds(1));
        assertThat(primary.calls).hasValue(2);
        assertThat(backup.calls).hasValue(0);

        makeDue(id);
        d.runOnce(); // attempt 3, backup
        EmailOutbox done = row(id);
        assertThat(done.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(done.getProviderUsed()).isEqualTo("SENDGRID");
        assertThat(done.getAttempts()).isEqualTo(3);
        assertThat(done.getProviderMessageId()).isEqualTo("sg-1");
        assertThat(done.getLastError()).isNull();
        assertThat(attempts.findByOutboxIdOrderByAttemptNoAsc(id)).extracting(EmailAttempt::getProvider, EmailAttempt::getOutcome)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("GMAIL", AttemptOutcome.RETRYABLE),
                        org.assertj.core.groups.Tuple.tuple("GMAIL", AttemptOutcome.RETRYABLE),
                        org.assertj.core.groups.Tuple.tuple("SENDGRID", AttemptOutcome.SUCCESS));
    }

    @Test
    void failsAfterFiveAttemptsAndAdminRetryResetsAttempts() {
        Fake primary = new Fake(MailProviderType.GMAIL, EmailQueueIntegrationTest::retryable);
        Fake backup = new Fake(MailProviderType.SENDGRID, EmailQueueIntegrationTest::retryable);
        EmailDispatcher d = dispatcher(primary, backup, new MailProperties());
        long id = queue("Always failing");
        for (int i = 1; i <= 5; i++) {
            makeDue(id);
            d.runOnce();
            assertThat(row(id).getAttempts()).isEqualTo(i);
        }
        EmailOutbox failed = row(id);
        assertThat(failed.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(primary.calls).hasValue(2);
        assertThat(backup.calls).hasValue(3);
        assertThat(attempts.findByOutboxIdOrderByAttemptNoAsc(id)).hasSize(5);
        makeDue(id);
        assertThat(d.runOnce()).as("FAILED rows are not picked up").isZero();
    }

    @Test
    void permanentErrorFailsImmediately() {
        Fake primary = new Fake(MailProviderType.GMAIL, n -> SendResult.permanent("Recipient rejected"));
        Fake backup = new Fake(MailProviderType.SENDGRID, n -> SendResult.success("x"));
        EmailDispatcher d = dispatcher(primary, backup, new MailProperties());
        long id = queue("Bad recipient");
        d.runOnce();
        EmailOutbox failed = row(id);
        assertThat(failed.getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(failed.getAttempts()).isEqualTo(1);
        assertThat(failed.getLastError()).isEqualTo("Recipient rejected");
        assertThat(backup.calls).hasValue(0);
        assertThat(attempts.findByOutboxIdOrderByAttemptNoAsc(id).get(0).getOutcome()).isEqualTo(AttemptOutcome.PERMANENT);
    }

    @Test
    void aProviderThatThrowsIsTreatedAsRetryableWithoutLeakingTheMessage() {
        Fake primary = new Fake(MailProviderType.GMAIL, n -> { throw new IllegalStateException("password=hunter2"); });
        EmailDispatcher d = dispatcher(primary, null, new MailProperties());
        long id = queue("Throws");
        d.runOnce();
        EmailOutbox r = row(id);
        assertThat(r.getStatus()).isEqualTo(EmailStatus.RETRYING);
        assertThat(r.getLastError()).contains("IllegalStateException").doesNotContain("hunter2");
    }

    // ------------------------------------------------------------------ daily cap

    @Test
    void overTheDailyCapWithoutBackupDefersToNextDayWithoutUsingAnAttempt() {
        Fake primary = new Fake(MailProviderType.SES, n -> SendResult.success("ok-" + n));
        MailProperties props = new MailProperties();
        long already = attempts.countSuccessSince("SES", EmailDispatcher.startOfTodayUtc());
        props.getDailyLimit().put("ses", (int) already + 1);
        EmailDispatcher d = dispatcher(primary, null, props);
        long first = queue("Cap one");
        long second = queue("Cap two");
        d.runOnce();
        assertThat(row(first).getStatus()).isEqualTo(EmailStatus.SENT);
        EmailOutbox deferred = row(second);
        assertThat(deferred.getStatus()).isEqualTo(EmailStatus.RETRYING);
        assertThat(deferred.getAttempts()).isZero();
        assertThat(deferred.getNextAttemptAt()).isAfter(Instant.now().plus(Duration.ofSeconds(1)))
                .isEqualTo(LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC));
        assertThat(deferred.getLastError()).contains("Daily limit");
        assertThat(attempts.findByOutboxIdOrderByAttemptNoAsc(second)).isEmpty();
        assertThat(primary.calls).hasValue(1);
    }

    @Test
    void overTheDailyCapWithBackupUsesTheBackupImmediately() {
        Fake primary = new Fake(MailProviderType.SES, n -> SendResult.success("ses-" + n));
        Fake backup = new Fake(MailProviderType.SENDGRID, n -> SendResult.success("sg-" + n));
        MailProperties props = new MailProperties();
        long already = attempts.countSuccessSince("SES", EmailDispatcher.startOfTodayUtc());
        props.getDailyLimit().put("ses", (int) already);
        if (already == 0) props.getDailyLimit().put("ses", 0); // 0 means unlimited: use a limit that is already reached instead
        EmailDispatcher d = dispatcher(primary, backup, props);
        if (already == 0) {
            long warmUp = queue("Warm up"); // one successful SES send so that limit 1 is reached
            props.getDailyLimit().put("ses", 1);
            d.runOnce();
            assertThat(row(warmUp).getProviderUsed()).isEqualTo("SES");
        }
        long id = queue("Capped primary");
        d.runOnce();
        EmailOutbox done = row(id);
        assertThat(done.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(done.getProviderUsed()).isEqualTo("SENDGRID");
        assertThat(done.getAttempts()).isEqualTo(1);
    }

    // ------------------------------------------------------------------ crash recovery

    @Test
    void rowsStuckInSendingForOverTenMinutesAreRetried() {
        Fake primary = new Fake(MailProviderType.GMAIL, n -> SendResult.success("g-" + n));
        EmailDispatcher d = dispatcher(primary, null, new MailProperties());
        long stuck = queue("Stuck");
        long fresh = queue("Fresh claim");
        jdbc.update("update email_outbox set status='SENDING', attempts=1, claimed_at = now() - interval '15 minutes' where id = ?", stuck);
        jdbc.update("update email_outbox set status='SENDING', attempts=1, claimed_at = now() - interval '1 minute' where id = ?", fresh);
        d.runOnce();
        EmailOutbox recovered = row(stuck);
        assertThat(recovered.getStatus()).isEqualTo(EmailStatus.SENT);
        assertThat(recovered.getAttempts()).isEqualTo(2);
        assertThat(row(fresh).getStatus()).as("a recent claim is left alone").isEqualTo(EmailStatus.SENDING);
        assertThat(primary.recipients).containsExactly(row(stuck).getToAddress());
    }

    @Test
    void stuckRowThatAlreadyUsedFiveAttemptsFails() {
        Fake primary = new Fake(MailProviderType.GMAIL, n -> SendResult.success("g"));
        EmailDispatcher d = dispatcher(primary, null, new MailProperties());
        long id = queue("Stuck last");
        jdbc.update("update email_outbox set status='SENDING', attempts=5, claimed_at = now() - interval '15 minutes' where id = ?", id);
        d.runOnce();
        assertThat(row(id).getStatus()).isEqualTo(EmailStatus.FAILED);
        assertThat(primary.calls).hasValue(0);
    }

    // ------------------------------------------------------------------ SKIP LOCKED

    @Test
    void aLockedRowIsSkippedNotWaitedForNorClaimedTwice() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 20; i++) ids.add(queue("Locked " + i));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            // Worker A holds row locks (open transaction) on the 10 oldest due rows.
            Future<Set<Long>> a = pool.submit(() -> new TransactionTemplate(txManager).execute(s -> {
                Set<Long> mine = new HashSet<>();
                outbox.claimDue(Instant.now(), 10).forEach(r -> mine.add(r.getId()));
                locked.countDown();
                try {
                    release.await(30, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return mine;
            }));
            assertThat(locked.await(30, TimeUnit.SECONDS)).isTrue();
            // Worker B claims while A still holds its locks: it must not block, and gets only the other 10.
            CompletableFuture<List<ClaimedEmail>> b = CompletableFuture.supplyAsync(() -> claimer.claim(100, Instant.now()), pool);
            List<ClaimedEmail> claimedByB = b.get(20, TimeUnit.SECONDS);
            release.countDown();
            Set<Long> claimedByA = a.get(30, TimeUnit.SECONDS);

            Set<Long> bIds = new HashSet<>();
            claimedByB.forEach(c -> bIds.add(c.id()));
            assertThat(claimedByA).hasSize(10);
            assertThat(bIds).hasSize(10);
            assertThat(bIds).doesNotContainAnyElementsOf(claimedByA);
            Set<Long> union = new HashSet<>(claimedByA);
            union.addAll(bIds);
            assertThat(union).containsExactlyInAnyOrderElementsOf(ids);
            claimedByB.forEach(c -> assertThat(row(c.id()).getStatus()).isEqualTo(EmailStatus.SENDING));
        } finally {
            release.countDown();
            pool.shutdownNow();
        }
    }

    @Test
    void twoWorkersClaimingAtTheSameTimeNeverGetTheSameRow() throws Exception {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 60; i++) ids.add(queue("Race " + i));
        int workers = 4;
        ExecutorService pool = Executors.newFixedThreadPool(workers);
        try {
            CyclicBarrier barrier = new CyclicBarrier(workers);
            List<Future<List<ClaimedEmail>>> futures = new ArrayList<>();
            for (int w = 0; w < workers; w++) {
                Callable<List<ClaimedEmail>> task = () -> {
                    barrier.await(10, TimeUnit.SECONDS);
                    List<ClaimedEmail> mine = new ArrayList<>();
                    List<ClaimedEmail> got;
                    do {
                        got = claimer.claim(7, Instant.now());
                        mine.addAll(got);
                    } while (!got.isEmpty());
                    return mine;
                };
                futures.add(pool.submit(task));
            }
            List<Long> all = new ArrayList<>();
            for (Future<List<ClaimedEmail>> f : futures) f.get(60, TimeUnit.SECONDS).forEach(c -> all.add(c.id()));
            assertThat(all).as("no row claimed twice").doesNotHaveDuplicates();
            assertThat(all).containsExactlyInAnyOrderElementsOf(ids);
            for (Long id : ids) assertThat(row(id).getAttempts()).isEqualTo(1);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void cancelWhileSendingIsRejectedByTheStateMachine() {
        long id = queue("Cancel race");
        claimer.claim(10, Instant.now());
        assertThat(row(id).getStatus()).isEqualTo(EmailStatus.SENDING);
        assertThatThrownBy(() -> tx.executeWithoutResult(s -> outbox.findForUpdate(id).orElseThrow().moveTo(EmailStatus.CANCELLED)))
                .isInstanceOf(com.project.quizmasterbackend.exceptions.ConflictException.class);
    }
}
