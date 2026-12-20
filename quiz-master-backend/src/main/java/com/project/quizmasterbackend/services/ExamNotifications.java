package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.email.NotificationCategory;
import com.project.quizmasterbackend.email.NotificationService;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAssignment;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizAssignmentRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The exam emails other than "assigned" and result/certificate: window set or changed, exam cancelled, submission receipt. Each is
 * queued after the change that caused it has committed (so a rollback leaves no email and a mail problem never fails the change), once per person (dedupe keys), and only to
 * active people with an address. All four are non-critical: a person who switched the category off gets a SKIPPED_PREFERENCE row in
 * the log instead. Exam reminders are in {@link ExamReminderService}.
 */
@Service
public class ExamNotifications {

    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.of("Asia/Kolkata"));

    private final NotificationService notifications;
    private final MailAfterCommit mail;
    private final AssignedStudents students;
    private final QuizAssignmentRepository assignments;
    private final QuizAttemptRepository attempts;
    private final MembershipRepository memberships;
    private final OrganisationRepository organisations;
    private final UserRepository users;
    private final String publicBaseUrl;

    public ExamNotifications(NotificationService notifications, MailAfterCommit mail, AssignedStudents students, QuizAssignmentRepository assignments,
                             QuizAttemptRepository attempts, MembershipRepository memberships, OrganisationRepository organisations,
                             UserRepository users, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.notifications = notifications;
        this.mail = mail;
        this.students = students;
        this.assignments = assignments;
        this.attempts = attempts;
        this.memberships = memberships;
        this.organisations = organisations;
        this.users = users;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** "2026-12-20 10:00 to 2026-12-20 12:00 (IST)", "opens ...", "closes ..." or "open any time". */
    public static String windowText(Instant starts, Instant ends) {
        if (starts == null && ends == null) return "open any time";
        if (starts != null && ends != null) return WHEN.format(starts) + " to " + WHEN.format(ends) + " (IST)";
        return starts != null ? "opens " + WHEN.format(starts) + " (IST)" : "closes " + WHEN.format(ends) + " (IST)";
    }

    public static String whenText(Instant at) {
        return WHEN.format(at) + " (IST)";
    }

    /** True for a published college quiz that is assigned to students (the only kind these emails concern). */
    private static boolean applies(Quiz quiz) {
        return quiz.getStatus() == QuizStatus.PUBLISHED && quiz.getVisibility() == QuizVisibility.ORGANISATION;
    }

    // ---------------------------------------------------------------- window set or changed

    /**
     * The exam window of a published, assigned quiz was set or changed: every assigned active student gets "quiz-scheduled" (dedupe
     * key: quiz, student and the quiz version before the change, so two different changes both notify and one change notifies once).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    /** Equal to the millisecond: the database keeps microseconds, a client sends milliseconds, and neither is a real change. */
    private static boolean sameMoment(Instant a, Instant b) {
        if (a == null || b == null) return a == b;
        return a.truncatedTo(java.time.temporal.ChronoUnit.MILLIS).equals(b.truncatedTo(java.time.temporal.ChronoUnit.MILLIS));
    }

    public void windowChanged(Quiz quiz, Instant oldStarts, Instant oldEnds, long versionBefore, Long actorUserId) {
        if (!applies(quiz)) return;
        if (sameMoment(oldStarts, quiz.getStartsAt()) && sameMoment(oldEnds, quiz.getEndsAt())) return;
        if (quiz.getEndsAt() != null && quiz.getEndsAt().isBefore(Instant.now())) return; // already over: nothing to schedule
        List<QuizAssignment> list = assignments.findByQuizIdOrderByIdAsc(quiz.getQuizId());
        if (list.isEmpty()) return;
        String college = collegeName(quiz);
        String now = windowText(quiz.getStartsAt(), quiz.getEndsAt());
        String before = windowText(oldStarts, oldEnds);
        String link = publicBaseUrl + "/my-exams";
        Set<Long> seen = new HashSet<>();
        students.forEachPage(list, (a, page) -> {
            List<User> fresh = page.stream().filter(u -> seen.add(u.getUserId()) && AccountEmails.reachable(u)).toList();
            Set<Long> off = notifications.disabledAmong(NotificationCategory.QUIZ_SCHEDULED, ids(fresh));
            List<Runnable> jobs = new java.util.ArrayList<>(fresh.size());
            for (User u : fresh) {
                String name = AccountEmails.nameOf(u);
                jobs.add(() -> notifications.send(NotificationCategory.QUIZ_SCHEDULED, u.getUserId(), off, new EmailRequest("quiz-scheduled",
                        Map.of("recipientName", name, "collegeName", college, "quizTitle", quiz.getTitle(), "windowText", now,
                                "previousWindowText", before, "quizLink", link),
                        u.getEmail(), name, quiz.getOwnerOrganisationId(), actorUserId, "sched:" + quiz.getQuizId() + ":" + u.getUserId() + ":v" + versionBefore)));
            }
            mail.queue("quiz-scheduled", jobs);
        });
    }

    // ---------------------------------------------------------------- cancelled

    /**
     * A published, assigned quiz stopped being available (unpublished or archived): every assigned active student who has not started
     * an attempt gets "exam-cancelled". Call with the quiz as it was while PUBLISHED ({@code wasPublished}) and its version before the change.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void quizWithdrawn(Quiz quiz, boolean wasPublished, long versionBefore, String reason, Long actorUserId) {
        if (!wasPublished || quiz.getVisibility() != QuizVisibility.ORGANISATION) return;
        List<QuizAssignment> list = assignments.findByQuizIdOrderByIdAsc(quiz.getQuizId());
        if (list.isEmpty()) return;
        cancel(quiz, list, Set.of(), Set.of(), "q" + versionBefore, reason, actorUserId);
    }

    /**
     * One assignment of a published quiz was removed: the students it reached, who are not reached by another assignment and have not
     * started an attempt, get "exam-cancelled". Call after the assignment was deleted.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void assignmentRemoved(Quiz quiz, QuizAssignment removed, Long actorUserId) {
        if (!applies(quiz)) return;
        List<QuizAssignment> remaining = assignments.findByQuizIdOrderByIdAsc(quiz.getQuizId());
        Set<Long> directLeft = remaining.stream().map(QuizAssignment::getUserId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Set<Long> deptsLeft = remaining.stream().map(QuizAssignment::getDepartmentId).filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        cancel(quiz, List.of(removed), directLeft, deptsLeft, "a" + removed.getId(), "This quiz is no longer assigned to you.", actorUserId);
    }

    private void cancel(Quiz quiz, List<QuizAssignment> reach, Set<Long> stillDirect, Set<Long> stillDepartments, String eventKey, String reason, Long actor) {
        String college = collegeName(quiz);
        String link = publicBaseUrl + "/my-exams";
        Set<Long> seen = new HashSet<>();
        students.forEachPage(reach, (a, page) -> {
            List<User> fresh = page.stream().filter(u -> !stillDirect.contains(u.getUserId()) && seen.add(u.getUserId()) && AccountEmails.reachable(u)).toList();
            if (fresh.isEmpty()) return;
            Set<Long> skip = new HashSet<>(attempts.userIdsWithAttempt(quiz.getQuizId(), ids(fresh)));
            if (!stillDepartments.isEmpty()) {
                for (Membership m : memberships.findActiveStudents(a.getOrganisationId(), ids(fresh))) {
                    if (m.getDepartments().stream().anyMatch(d -> stillDepartments.contains(d.getId()))) skip.add(m.getUser().getUserId());
                }
            }
            Set<Long> off = notifications.disabledAmong(NotificationCategory.EXAM_CANCELLED, ids(fresh));
            List<Runnable> jobs = new java.util.ArrayList<>(fresh.size());
            for (User u : fresh) {
                if (skip.contains(u.getUserId())) continue;
                String name = AccountEmails.nameOf(u);
                jobs.add(() -> notifications.send(NotificationCategory.EXAM_CANCELLED, u.getUserId(), off, new EmailRequest("exam-cancelled",
                        Map.of("recipientName", name, "collegeName", college, "quizTitle", quiz.getTitle(), "reasonText", reason, "quizLink", link),
                        u.getEmail(), name, quiz.getOwnerOrganisationId(), actor, "cancel:" + quiz.getQuizId() + ":" + u.getUserId() + ":" + eventKey)));
            }
            mail.queue("exam-cancelled", jobs);
        });
    }

    // ---------------------------------------------------------------- receipt

    /**
     * A submitted attempt that is not published yet (it waits for marking or for the examiner): "attempt-submitted" to the student.
     * Never called for a result that was published at once (instant results send no email, as before).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void attemptReceipt(QuizAttempt attempt, Quiz quiz) {
        if (attempt.getStatus() == AttemptStatus.PUBLISHED || attempt.getStatus() == AttemptStatus.IN_PROGRESS) return;
        User u = users.findById(attempt.getUserId()).orElse(null);
        if (!AccountEmails.reachable(u)) return;
        String note = attempt.getStatus() == AttemptStatus.EVALUATED
                ? "Your answers are marked. You will get another email when your result is published."
                : "Some answers are marked by your examiner. You will get another email when your result is published.";
        String name = AccountEmails.nameOf(u);
        Instant at = attempt.getSubmittedAt() == null ? Instant.now() : attempt.getSubmittedAt();
        mail.queue("attempt-submitted", () -> notifications.send(NotificationCategory.ATTEMPT_RECEIPT, u.getUserId(), new EmailRequest("attempt-submitted",
                Map.of("recipientName", name, "quizTitle", quiz.getTitle(), "submittedAtText", whenText(at), "resultsNote", note,
                        "resultsLink", publicBaseUrl + "/my-exams"),
                u.getEmail(), name, attempt.getOrganisationId(), null, "receipt:" + attempt.getId())));
    }

    // ---------------------------------------------------------------- helpers

    String collegeName(Quiz quiz) {
        Organisation college = organisations.findById(quiz.getOwnerOrganisationId()).orElse(null);
        return college == null ? "Your college" : college.getName();
    }

    private static List<Long> ids(List<User> users) {
        return users.stream().map(User::getUserId).toList();
    }
}
