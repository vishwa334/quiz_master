package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.email.NotificationCategory;
import com.project.quizmasterbackend.email.NotificationService;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAssignment;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAssignmentRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Exam reminders (default 24 hours and 1 hour before the exam opens; the times are the platform setting examReminderOffsets). The job
 * ({@link com.project.quizmasterbackend.configurations.ExamReminderJob}) calls {@link #runOnce} every 5 minutes.
 * <p>For each published college quiz that opens within the longest offset, the reminder that is due is the shortest offset that is not
 * shorter than the time left (so a quiz 3 hours away gets the 24 hour reminder, one 40 minutes away the 1 hour reminder). It goes to
 * every active assigned student who has not started the quiz and has not switched reminders off (those get a SKIPPED_PREFERENCE row).
 * A quiz published after the reminder time already told its students the window in the assignment email, so it gets no reminder for
 * that offset. Each (quiz, offset, start time) is processed once: a marker row in exam_reminder_run is written in the same transaction
 * as the emails, so two servers or two ticks never send twice; the dedupe key per person is a second guard. A rescheduled exam has a
 * new start time and so gets its reminders again.
 */
@Service
public class ExamReminderService {

    private static final Logger log = LoggerFactory.getLogger(ExamReminderService.class);
    static final int QUIZ_PAGE = 100;

    private final QuizRepository quizzes;
    private final QuizAssignmentRepository assignments;
    private final QuizAttemptRepository attempts;
    private final OrganisationRepository organisations;
    private final AssignedStudents students;
    private final NotificationService notifications;
    private final MailAfterCommit mail;
    private final PlatformSettings settings;
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    private final String publicBaseUrl;

    public ExamReminderService(QuizRepository quizzes, QuizAssignmentRepository assignments, QuizAttemptRepository attempts,
                               OrganisationRepository organisations, AssignedStudents students, NotificationService notifications, MailAfterCommit mail,
                               PlatformSettings settings, JdbcTemplate jdbc, PlatformTransactionManager txManager,
                               @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.quizzes = quizzes;
        this.assignments = assignments;
        this.attempts = attempts;
        this.organisations = organisations;
        this.students = students;
        this.notifications = notifications;
        this.mail = mail;
        this.settings = settings;
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(txManager);
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** @return how many reminder emails were queued (not counting the skipped ones) */
    public int runOnce() {
        return runOnce(Instant.now());
    }

    public int runOnce(Instant now) {
        List<Duration> offsets = settings.examReminderOffsets(); // shortest first
        if (offsets.isEmpty()) return 0;
        Instant until = now.plus(offsets.get(offsets.size() - 1));
        int queued = 0;
        long after = 0;
        while (true) {
            List<Quiz> page = quizzes.upcomingForReminders(now, until, after, PageRequest.of(0, QUIZ_PAGE));
            for (Quiz q : page) {
                try {
                    Integer n = tx.execute(status -> remindQuiz(q.getQuizId(), now, offsets));
                    queued += n == null ? 0 : n;
                } catch (RuntimeException e) {
                    log.error("Exam reminders for quiz {} failed: {}", q.getQuizId(), e.getClass().getSimpleName());
                }
            }
            if (page.size() < QUIZ_PAGE) break;
            after = page.get(page.size() - 1).getQuizId();
        }
        return queued;
    }

    private int remindQuiz(long quizId, Instant now, List<Duration> offsets) {
        Quiz quiz = quizzes.findById(quizId).orElse(null);
        if (quiz == null || quiz.getStatus() != QuizStatus.PUBLISHED || quiz.getVisibility() != QuizVisibility.ORGANISATION
                || quiz.getStartsAt() == null || !quiz.getStartsAt().isAfter(now)) return 0;
        Duration left = Duration.between(now, quiz.getStartsAt());
        Duration due = offsets.stream().filter(o -> o.compareTo(left) >= 0).findFirst().orElse(null); // shortest offset not shorter than the time left
        if (due == null) return 0;
        // The marker comes first: when it already exists (another tick or server did this) nothing more is done.
        int fresh = jdbc.update("insert into exam_reminder_run (quiz_id, reminder, starts_at, queued) values (?, ?, ?, 0) on conflict do nothing",
                quizId, due.toString(), java.sql.Timestamp.from(quiz.getStartsAt()));
        if (fresh == 0) return 0;
        Instant reminderTime = quiz.getStartsAt().minus(due);
        if (quiz.getPublishedAt() != null && quiz.getPublishedAt().isAfter(reminderTime)) return 0; // published too late: the assignment email said it

        List<QuizAssignment> list = assignments.findByQuizIdOrderByIdAsc(quizId);
        if (list.isEmpty()) return 0;
        String college = organisations.findById(quiz.getOwnerOrganisationId()).map(Organisation::getName).orElse("Your college");
        String startsAt = ExamNotifications.whenText(quiz.getStartsAt());
        String window = ExamNotifications.windowText(quiz.getStartsAt(), quiz.getEndsAt());
        String startsIn = humanize(due);
        String link = publicBaseUrl + "/my-exams";
        String key = "reminder:" + quizId + ":%d:" + due + ":" + quiz.getStartsAt().getEpochSecond();
        AtomicInteger count = new AtomicInteger();
        // The marker above says "done" before the mails exist (they are queued after this transaction commits). When a mail cannot be queued the
        // marker is taken back, so the next tick does the quiz again; mails that did get through are skipped by their dedupe keys.
        Runnable undo = () -> jdbc.update("delete from exam_reminder_run where quiz_id = ? and reminder = ? and starts_at = ?",
                quizId, due.toString(), java.sql.Timestamp.from(quiz.getStartsAt()));
        Set<Long> seen = new HashSet<>();
        students.forEachPage(list, (a, page) -> {
            List<User> fresher = page.stream().filter(u -> seen.add(u.getUserId()) && AccountEmails.reachable(u)).toList();
            if (fresher.isEmpty()) return;
            List<Long> ids = fresher.stream().map(User::getUserId).toList();
            Set<Long> started = new HashSet<>(attempts.userIdsWithAttempt(quizId, ids));
            Set<Long> off = notifications.disabledAmong(NotificationCategory.EXAM_REMINDER, ids);
            List<Runnable> jobs = new java.util.ArrayList<>(fresher.size());
            for (User u : fresher) {
                if (started.contains(u.getUserId())) continue;
                String name = AccountEmails.nameOf(u);
                jobs.add(() -> notifications.send(NotificationCategory.EXAM_REMINDER, u.getUserId(), off, new EmailRequest("exam-reminder",
                        Map.of("recipientName", name, "collegeName", college, "quizTitle", quiz.getTitle(), "startsAtText", startsAt,
                                "startsInText", startsIn, "windowText", window, "quizLink", link),
                        u.getEmail(), name, quiz.getOwnerOrganisationId(), null, key.formatted(u.getUserId()))));
                if (!off.contains(u.getUserId())) count.incrementAndGet();
            }
            mail.queue("exam-reminder", jobs, undo);
        });
        jdbc.update("update exam_reminder_run set queued = ? where quiz_id = ? and reminder = ? and starts_at = ?",
                count.get(), quizId, due.toString(), java.sql.Timestamp.from(quiz.getStartsAt()));
        return count.get();
    }

    /** "2 days", "1 day", "24 hours", "1 hour", "30 minutes". */
    static String humanize(Duration d) {
        long minutes = d.toMinutes();
        if (minutes >= 1440 && minutes % 1440 == 0) return plural(minutes / 1440, "day");
        if (minutes >= 60 && minutes % 60 == 0) return plural(minutes / 60, "hour");
        return plural(minutes, "minute");
    }

    private static String plural(long n, String unit) {
        return n + " " + unit + (n == 1 ? "" : "s");
    }
}
