package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.dto.ContactRequest;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.email.NotificationService;
import com.project.quizmasterbackend.learning.LearningEmails;
import com.project.quizmasterbackend.learning.LearningItem;
import com.project.quizmasterbackend.learning.LearningItemRepository;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.services.AccountEmails;
import com.project.quizmasterbackend.services.ContactService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;

/**
 * Phase 14c, "email after commit" everywhere, on the real schema "it_test": a mail is queued only when the action that wanted it has
 * committed (a rollback leaves no outbox row), a mail problem never fails the action, and outside a transaction the mail is queued at once.
 * The properties and spies are the same as in MustHaveRegressionIntegrationTest so both classes share one application context.
 */
@org.junit.jupiter.api.Tag("integration")
@org.springframework.boot.test.context.SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "spring.datasource.hikari.maximum-pool-size=4",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.frontend.index-path=target/learning-seo-index.html",
        "app.learning.home-cache-seconds=0",
        "app.payments.stripe.secret-key=sk_test_fake_key_for_regression_tests_only",
        "app.payments.stripe.webhook-secret=whsec_fake_secret_for_regression_tests_only"
})
class MailAfterCommitIntegrationTest extends ReportsTestBase {

    @Autowired PlatformTransactionManager txManager;
    @Autowired AccountEmails accountEmails;
    @Autowired LearningEmails learningEmails;
    @Autowired LearningItemRepository items;
    @Autowired ContactService contact;
    @Autowired MailAfterCommit mailAfterCommit;
    @Autowired com.project.quizmasterbackend.services.ExamReminderService reminders;
    @SpyBean NotificationService notificationSpy;
    @SpyBean EmailService emailSpy;

    private TransactionTemplate tx() {
        return new TransactionTemplate(txManager);
    }

    private User user(Person p) {
        return users.findById(p.id()).orElseThrow();
    }

    // ------------------------------------------------------------------ rollback: no mail

    @Test
    void aRolledBackActionLeavesNoMailForAccountMails() throws Exception {
        Person p = registerUser();
        User u = user(p);
        int verifyBefore = mails("email-verify", emailOf(p)); // registering already queued one
        tx().executeWithoutResult(status -> {
            accountEmails.passwordReset(u, "10.0.0.1");
            accountEmails.verification(u, "10.0.0.1");
            accountEmails.passwordChanged(u);
            // inside the transaction nothing is queued yet
            assertThat(mails("password-reset", emailOf(p))).isZero();
            status.setRollbackOnly();
        });
        assertThat(mails("password-reset", emailOf(p))).isZero();
        assertThat(mails("email-verify", emailOf(p))).isEqualTo(verifyBefore);
        assertThat(mails("password-changed", emailOf(p))).isZero();
    }

    @Test
    void aCommittedActionQueuesItsMailsOnceAndOutsideATransactionTheMailIsQueuedAtOnce() throws Exception {
        Person p = registerUser();
        User u = user(p);
        tx().executeWithoutResult(status -> accountEmails.passwordChanged(u));
        assertThat(mails("password-changed", emailOf(p))).isEqualTo(1);

        // no transaction around the call (AccountEmails is @Transactional itself, so the mail follows its commit)
        accountEmails.passwordChanged(u);
        assertThat(mails("password-changed", emailOf(p))).isEqualTo(2);
    }

    @Test
    void aRolledBackLearningDecisionLeavesNoMail() throws Exception {
        Creator c = newCreator();
        long id = create(c.token(), "BLOG", "Rollback blog " + uniq("rb"));
        LearningItem item = items.findById(id).orElseThrow();
        String to = jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId());
        tx().executeWithoutResult(status -> {
            learningEmails.approved(item, "ev-" + uniq("e"));
            learningEmails.rejected(item, "Not good enough", "ev-" + uniq("e"));
            learningEmails.takenDown(item, "Removed", "ev-" + uniq("e"));
            status.setRollbackOnly();
        });
        assertThat(count("select count(*) from email_outbox where to_address = ? and template like 'learning-%'", to)).isZero();
        String key = "ev-" + uniq("e");
        tx().executeWithoutResult(status -> learningEmails.approved(item, key));
        assertThat(count("select count(*) from email_outbox where to_address = ? and template = 'learning-approved'", to)).isEqualTo(1);
        // the same event again is deduplicated, as before
        tx().executeWithoutResult(status -> learningEmails.approved(item, key));
        assertThat(count("select count(*) from email_outbox where to_address = ? and template = 'learning-approved'", to)).isEqualTo(1);
    }

    @Test
    void aRolledBackContactMessageLeavesNoMailForTheAdmins() throws Exception {
        enableContactForm();
        ContactRequest req = new ContactRequest("Visitor", "visitor" + uniq("v") + "@example.test", "Hello " + uniq("s"), "A message", null);
        int before = count("select count(*) from email_outbox where template = 'contact-received'");
        tx().executeWithoutResult(status -> {
            contact.submit(req, "10.77.0.1");
            status.setRollbackOnly();
        });
        assertThat(count("select count(*) from email_outbox where template = 'contact-received'")).isEqualTo(before);
        assertThat(count("select count(*) from contact_message where subject = ?", req.subject())).isZero();
        tx().executeWithoutResult(status -> contact.submit(req, "10.77.0.1"));
        assertThat(count("select count(*) from email_outbox where template = 'contact-received'")).isGreaterThan(before);
    }

    @Test
    void oneBadMailInABatchDoesNotTakeTheOthersWithIt() throws Exception {
        Person p1 = registerUser();
        Person p2 = registerUser();
        List<Runnable> jobs = List.of(
                () -> emailSpy.queue(changed(p1)),
                () -> {
                    throw new IllegalArgumentException("Recipient address is not valid");
                },
                () -> emailSpy.queue(changed(p2)));
        tx().executeWithoutResult(status -> mailAfterCommit.queue("batch", jobs));
        assertThat(mails("password-changed", emailOf(p1))).isEqualTo(1);
        assertThat(mails("password-changed", emailOf(p2))).isEqualTo(1);
        // a rolled back batch queues nothing
        Person p3 = registerUser();
        tx().executeWithoutResult(status -> {
            mailAfterCommit.queue("batch", List.of(() -> emailSpy.queue(changed(p3))));
            status.setRollbackOnly();
        });
        assertThat(mails("password-changed", emailOf(p3))).isZero();
    }

    private EmailRequest changed(Person p) {
        return new EmailRequest("password-changed", Map.of("recipientName", "Test", "changedOn", "2026-12-20", "loginLink", "https://quiz.example/login"),
                emailOf(p), "Test", null, null, null);
    }

    // ------------------------------------------------------------------ a mail problem never fails the action

    @Test
    void aMailOutageDoesNotFailTheActionsThatSendAccountLearningContactAndRoleMails() throws Exception {
        enableContactForm();
        Person target = registerUser();
        Creator creator = newCreator();
        long item = create(creator.token(), "BLOG", "Outage blog " + uniq("ob"));
        act(creator.token(), item, "submit", 200);
        try {
            doThrow(new IllegalStateException("mail system down")).when(notificationSpy).send(any(), anyLong(), any());
            doThrow(new IllegalStateException("mail system down")).when(emailSpy).queue(any());

            // forgot password: still accepted
            post(null, "/api/auth/forgot-password", Map.of("usernameOrEmail", target.username()), 202);
            // contact form: the message is stored
            String subject = "Outage " + uniq("o");
            post(null, "/api/public/contact", Map.of("name", "Visitor", "email", "v@example.test", "subject", subject, "message", "Still works"), 202);
            assertThat(count("select count(*) from contact_message where subject = ?", subject)).isEqualTo(1);
            // the examiner approves the learning item: it is published
            post(adminToken, "/api/admin/learning/" + item + "/approve", null, 200);
            assertThat(status(item)).isEqualTo("PUBLISHED");
            // a platform role change: the role is changed
            JsonNode changed = put(adminToken, "/api/admin/users/" + target.id() + "/platform-roles", Map.of("roles", List.of("ADMIN"), "reason", "Mail is down"), 200);
            assertThat(changed.get("roles").toString()).contains("ADMIN");
            assertThat(count("select count(*) from user_role where user_id = ? and role_id = 'ADMIN'", target.id())).isEqualTo(1);
            // no mail was queued by any of them
            assertThat(mails("platform-role-changed", emailOf(target))).isZero();
            assertThat(mails("password-reset", emailOf(target))).isZero();
        } finally {
            reset(notificationSpy, emailSpy);
        }
    }

    @Test
    void aMailOutageDoesNotFailAMemberImportOrAnAssignment() throws Exception {
        College college = newCollege();
        long dept = dept(college, "Outage");
        try {
            doThrow(new IllegalStateException("mail system down")).when(notificationSpy).send(any(), anyLong(), any());
            doThrow(new IllegalStateException("mail system down")).when(emailSpy).queue(any());
            doThrow(new IllegalStateException("mail system down")).when(notificationSpy).send(any(), anyLong(), any(), any());
            // adding a member and assigning a quiz to the department go through
            String user = uniq("stu");
            post(college.admin().token(), "/api/org/members", Map.of("firstName", "Mem", "lastName", "Ber", "email", user + "@example.test",
                    "username", user, "role", "STUDENT", "registrationNo", "R" + uniq("r"), "departmentIds", List.of(dept)), 200);
            long quiz = post(college.admin().token(), "/api/org/quizzes", Map.of("title", "Outage quiz " + uniq("q"), "description", "About", "durationMinutes", 30), 200).get("id").asLong();
            post(college.admin().token(), "/api/org/quizzes/" + quiz + "/questions/new", Map.of("type", "SINGLE_CHOICE", "content", "One " + uniq("x"), "marks", 5,
                    "options", List.of(Map.of("text", "A", "correct", false), Map.of("text", "B", "correct", true))), 200);
            post(college.admin().token(), "/api/org/quizzes/" + quiz + "/assignments", Map.of("departmentIds", List.of(dept)), 200);
            post(college.admin().token(), "/api/org/quizzes/" + quiz + "/publish", null, 200);
            assertThat(count("select count(*) from quizzes where quiz_id = ? and status = 'PUBLISHED'", quiz)).isEqualTo(1);
        } finally {
            reset(notificationSpy, emailSpy);
        }
    }

    // ------------------------------------------------------------------ a reminder whose mail failed is retried

    private long reminderQuiz(College c, long dept) throws Exception {
        long quiz = quiz(c.admin().token(), List.of(dept), Map.of());
        // the exam opens in 23 hours and was published days ago: the 24 hour reminder is due now
        jdbc.update("update quizzes set starts_at = now() + interval '23 hours', ends_at = now() + interval '30 hours', published_at = now() - interval '3 days' where quiz_id = ?", quiz);
        return quiz;
    }

    private int reminderMails(long quiz) {
        return count("select count(*) from email_outbox where template = 'exam-reminder' and dedupe_key like ?", "reminder:" + quiz + ":%");
    }

    @Test
    void aReminderWhoseMailsCouldNotBeQueuedIsDoneAgainOnTheNextTickWithoutDuplicates() throws Exception {
        College c = newCollege();
        long d = dept(c, "Remind");
        Member s1 = member(c, "STUDENT", d), s2 = member(c, "STUDENT", d);
        long quiz = reminderQuiz(c, d);
        java.time.Instant now = java.time.Instant.now();
        try {
            doThrow(new IllegalStateException("mail system down")).when(notificationSpy).send(any(), anyLong(), any(), any());
            reminders.runOnce(now);
        } finally {
            reset(notificationSpy, emailSpy);
        }
        assertThat(reminderMails(quiz)).as("the mail system was down").isZero();
        assertThat(count("select count(*) from exam_reminder_run where quiz_id = ?", quiz)).as("so the marker was taken back").isZero();

        reminders.runOnce(now.plusSeconds(300)); // the next tick
        assertThat(reminderMails(quiz)).isEqualTo(2);
        assertThat(mails("exam-reminder", emailOf(s1.username()))).isEqualTo(1);
        assertThat(count("select count(*) from exam_reminder_run where quiz_id = ?", quiz)).isEqualTo(1);

        reminders.runOnce(now.plusSeconds(600)); // done: nothing more
        assertThat(reminderMails(quiz)).isEqualTo(2);
        assertThat(mails("exam-reminder", emailOf(s2.username()))).isEqualTo(1);
    }

    @Test
    void aReminderThatFailedForOnePersonIsRetriedAndOnlyThatPersonGetsItLater() throws Exception {
        College c = newCollege();
        long d = dept(c, "Remind");
        Member s1 = member(c, "STUDENT", d), s2 = member(c, "STUDENT", d);
        long quiz = reminderQuiz(c, d);
        java.time.Instant now = java.time.Instant.now();
        try {
            doThrow(new IllegalStateException("one mailbox failed")).when(notificationSpy)
                    .send(any(), org.mockito.ArgumentMatchers.eq(s1.id()), any(), any());
            reminders.runOnce(now);
        } finally {
            reset(notificationSpy, emailSpy);
        }
        assertThat(reminderMails(quiz)).as("the other student's mail got through").isEqualTo(1);
        assertThat(mails("exam-reminder", emailOf(s2.username()))).isEqualTo(1);
        assertThat(count("select count(*) from exam_reminder_run where quiz_id = ?", quiz)).isZero();

        reminders.runOnce(now.plusSeconds(300));
        assertThat(reminderMails(quiz)).isEqualTo(2);
        assertThat(mails("exam-reminder", emailOf(s1.username()))).isEqualTo(1);
        assertThat(mails("exam-reminder", emailOf(s2.username()))).as("no duplicate").isEqualTo(1);
        reminders.runOnce(now.plusSeconds(600));
        assertThat(reminderMails(quiz)).isEqualTo(2);
    }

    private String emailOf(String username) {
        return username + "@example.test";
    }

    private void enableContactForm() throws Exception {
        put(adminToken, "/api/admin/notification-settings", Map.of("requireVerifiedEmailToAttempt", false,
                "examReminderOffsets", List.of("PT24H", "PT1H"), "contactFormEnabled", true), 200);
    }
}
