package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamRequests;
import com.project.quizmasterbackend.dto.LiveAttemptItem;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.dto.PublishResultsView;
import com.project.quizmasterbackend.dto.StaffAttemptDetail;
import com.project.quizmasterbackend.dto.StaffAttemptItem;
import com.project.quizmasterbackend.email.EmailAttachmentRef;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptEvent;
import com.project.quizmasterbackend.models.AttemptEventType;
import com.project.quizmasterbackend.models.AttemptStatus;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.AttemptAnswerRepository;
import com.project.quizmasterbackend.repository.AttemptEventRepository;
import com.project.quizmasterbackend.repository.CertificateRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AttemptStaffScope.Scope;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The staff side of the examination engine: the attempts of a quiz (list, one attempt with the correct answers and the
 * integrity timeline), marking written answers, publishing results, and the live monitor. Who sees what is decided in one
 * place ({@link AttemptStaffScope}); anything outside it is a 404. Evaluation and publishing are audited and run under the
 * attempt's row lock where a single attempt changes.
 */
@Service
public class AttemptStaffService {

    static final int MAX_PUBLISH_IDS = 1000;
    private static final int PUBLISH_PAGE = 200;

    private final AttemptStaffScope scopes;
    private final QuizRepository quizzes;
    private final QuizAttemptRepository attempts;
    private final AttemptAnswerRepository answers;
    private final AttemptEventRepository events;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final AttemptFinalizer finalizer;
    private final AttemptJdbc jdbc;
    private final AuditService audit;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final String publicBaseUrl;
    private final CertificateRepository certificateRepository;

    public AttemptStaffService(AttemptStaffScope scopes, QuizRepository quizzes, QuizAttemptRepository attempts,
                               AttemptAnswerRepository answers, AttemptEventRepository events, UserRepository users,
                               MembershipRepository memberships, AttemptFinalizer finalizer, AttemptJdbc jdbc, AuditService audit,
                               EmailService emails, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl,
                               CertificateRepository certificateRepository, MailAfterCommit mail) {
        this.mail = mail;
        this.certificateRepository = certificateRepository;
        this.scopes = scopes;
        this.quizzes = quizzes;
        this.attempts = attempts;
        this.answers = answers;
        this.events = events;
        this.users = users;
        this.memberships = memberships;
        this.finalizer = finalizer;
        this.jdbc = jdbc;
        this.audit = audit;
        this.emails = emails;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // ---------------------------------------------------------------- lists

    /** The attempts at one quiz, newest first. status and q (student name, username, e-mail or registration number) are optional filters. */
    @Transactional(readOnly = true)
    public CursorPage<StaffAttemptItem> list(long quizId, AttemptStatus status, String q, Long cursor, int limit) {
        Scope scope = scopes.current();
        Quiz quiz = requireQuiz(quizId, scope);
        Specification<QuizAttempt> spec = Specification.<QuizAttempt>where(scopes.visible(scope))
                .and((root, query, cb) -> cb.equal(root.get("quizId"), quizId));
        if (status != null) spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), status));
        if (SpecSupport.hasText(q)) spec = spec.and(scopes.matching(q.length() > 100 ? q.substring(0, 100) : q, scope.organisationId()));
        List<QuizAttempt> rows = CursorPaging.fetch(attempts, spec, cursor, limit);
        return CursorPaging.page(rows, limit, QuizAttempt::getId, page -> {
            Map<Long, StaffAttemptItem.StudentRef> students = students(page.stream().map(QuizAttempt::getUserId).collect(Collectors.toSet()), scope.organisationId());
            Map<Long, Long> certificates = certificateRepository.findIssuedByAttemptIds(page.stream().map(QuizAttempt::getId).toList()).stream()
                    .collect(Collectors.toMap(c -> c.getAttemptId(), c -> c.getId(), (x, y) -> x));
            return page.stream().map(a -> new StaffAttemptItem(a.getId(), a.getAttemptNo(), students.get(a.getUserId()), a.getStatus(),
                    a.getSubmitReason(), a.getStartedAt(), a.getSubmittedAt(), a.getScore(), a.getMaxScore(), a.getPendingCount(),
                    a.getPassed(), a.getIntegrityCount(), a.getPublishedAt(), a.getPercentage(),
                    quiz.isShowGrades() ? a.getGrade() : null, a.getVerificationCode(), certificates.get(a.getId()))).toList();
        });
    }

    /** Students taking the quiz right now: progress, time left, last activity and the number of warning events. */
    @Transactional(readOnly = true)
    public CursorPage<LiveAttemptItem> live(long quizId, Long cursor, int limit) {
        Scope scope = scopes.current();
        requireQuiz(quizId, scope);
        Specification<QuizAttempt> spec = Specification.<QuizAttempt>where(scopes.visible(scope))
                .and((root, query, cb) -> cb.equal(root.get("quizId"), quizId))
                .and((root, query, cb) -> cb.equal(root.get("status"), AttemptStatus.IN_PROGRESS));
        List<QuizAttempt> rows = CursorPaging.fetch(attempts, spec, cursor, limit);
        Instant now = Instant.now();
        return CursorPaging.page(rows, limit, QuizAttempt::getId, page -> {
            Map<Long, StaffAttemptItem.StudentRef> students = students(page.stream().map(QuizAttempt::getUserId).collect(Collectors.toSet()), scope.organisationId());
            Map<Long, AttemptJdbc.AnswerStats> stats = jdbc.answerStats(page.stream().map(QuizAttempt::getId).toList());
            return page.stream().map(a -> {
                AttemptJdbc.AnswerStats s = stats.get(a.getId());
                Instant last = s == null || s.lastAnswerAt() == null ? a.getStartedAt() : s.lastAnswerAt();
                return new LiveAttemptItem(a.getId(), a.getAttemptNo(), students.get(a.getUserId()), a.getStartedAt(), a.getDeadlineAt(),
                        Math.max(0, Duration.between(now, a.getDeadlineAt()).toSeconds()), s == null ? 0 : s.answered(),
                        a.getSnapshot().questions().size(), last, a.getIntegrityCount());
            }).toList();
        });
    }

    // ---------------------------------------------------------------- one attempt

    @Transactional(readOnly = true)
    public StaffAttemptDetail detail(long attemptId) {
        Scope scope = scopes.current();
        QuizAttempt a = attempts.findBy(visibleById(scope, attemptId), q -> q.first()).orElseThrow(() -> new NotFoundException("Attempt", attemptId));
        return detailOf(a, scope);
    }

    private StaffAttemptDetail detailOf(QuizAttempt a, Scope scope) {
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        Map<Long, AttemptAnswer> saved = answers.findByAttemptId(a.getId()).stream().collect(Collectors.toMap(AttemptAnswer::getQuestionId, Function.identity()));
        List<StaffAttemptDetail.Answer> list = new ArrayList<>();
        boolean negative = a.getSnapshot().negativeMarking();
        int position = 1;
        for (ExamSnapshot.Q q : a.getSnapshot().questions()) {
            AttemptAnswer s = saved.get(q.id());
            List<Long> selected = s == null ? List.of() : s.getSelectedOptionIds();
            List<StaffAttemptDetail.Option> options = q.options().stream()
                    .map(o -> new StaffAttemptDetail.Option(o.id(), o.text(), o.correct(), selected.contains(o.id()))).toList();
            BigDecimal auto = s == null ? null : s.getAutoMarks();
            BigDecimal awarded = s == null ? null : s.getAwardedMarks();
            boolean written = q.type() == QuestionType.DESCRIPTIVE;
            boolean answered = s != null && !s.blank();
            list.add(new StaffAttemptDetail.Answer(q.id(), position++, q.type(), q.text(),
                    q.imageKey() == null ? null : MediaView.URL_PREFIX + q.imageKey(), q.marks(), negative ? q.negativeMarks() : BigDecimal.ZERO,
                    q.explanation(), options, q.acceptedAnswers().stream().map(x -> new StaffAttemptDetail.Accepted(x.answer(), x.caseSensitive())).toList(),
                    selected, s == null ? null : s.getTextAnswer(), s != null && s.isMarkedForReview(), s != null && s.isVisited(),
                    auto, awarded, awarded != null ? awarded : auto, s == null ? null : s.getCorrect(),
                    written && answered && awarded == null && a.getStatus() != AttemptStatus.IN_PROGRESS,
                    s == null ? null : s.getEvaluatorComment(), s == null ? null : s.getEvaluatedBy(), s == null ? null : s.getEvaluatedAt()));
        }
        Map<AttemptEventType, Long> summary = new EnumMap<>(AttemptEventType.class);
        for (Object[] r : events.countsByType(a.getId())) summary.put((AttemptEventType) r[0], (Long) r[1]);
        List<StaffAttemptDetail.Event> timeline = events.findByAttemptIdOrderByIdAsc(a.getId()).stream()
                .map((AttemptEvent e) -> new StaffAttemptDetail.Event(e.getType(), e.getOccurredAt(), e.getDetails())).toList();
        return new StaffAttemptDetail(a.getId(), a.getQuizId(), quiz.getTitle(), a.getAttemptNo(),
                students(Set.of(a.getUserId()), scope.organisationId()).get(a.getUserId()), a.getStatus(), a.getSubmitReason(), a.getStartedAt(),
                a.getDeadlineAt(), a.getSubmittedAt(), a.getEvaluatedAt(), a.getPublishedAt(), a.getScore(), a.getMaxScore(), a.getPassed(),
                a.getCorrectCount(), a.getIncorrectCount(), a.getAttemptedCount(), a.getUnattemptedCount(), a.getPendingCount(),
                a.getTimeTakenSeconds(), negative, list, a.getEventCount(), a.getIntegrityCount(), summary, timeline);
    }

    // ---------------------------------------------------------------- marking

    /** Awards marks (0 to the question's marks) and a comment to a written answer, then re-marks the attempt. Not after it is PUBLISHED. */
    @Transactional
    public StaffAttemptDetail evaluate(long attemptId, long questionId, ExamRequests.EvaluationRequest req) {
        Scope scope = scopes.current();
        if (req == null || req.awardedMarks() == null) throw new FieldValidationException("awardedMarks", "Enter the marks to award");
        if (attempts.findBy(visibleById(scope, attemptId), q -> q.first()).isEmpty()) throw new NotFoundException("Attempt", attemptId);
        QuizAttempt a = attempts.lockById(attemptId).orElseThrow(() -> new NotFoundException("Attempt", attemptId));
        if (a.getStatus() == AttemptStatus.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "ATTEMPT_NOT_SUBMITTED", "The student has not submitted this attempt yet.");
        }
        if (a.getStatus() == AttemptStatus.PUBLISHED) {
            throw new ApiException(HttpStatus.CONFLICT, "ATTEMPT_PUBLISHED", "This result is already published and can no longer be changed.");
        }
        ExamSnapshot.Q q = a.getSnapshot().questions().stream().filter(x -> x.id() == questionId).findFirst()
                .orElseThrow(() -> new NotFoundException("Question", questionId));
        if (q.type() != QuestionType.DESCRIPTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_A_WRITTEN_ANSWER", "Only written (descriptive) answers are marked by hand.");
        }
        BigDecimal marks = req.awardedMarks();
        if (marks.signum() < 0 || marks.compareTo(q.marks()) > 0 || marks.stripTrailingZeros().scale() > 2) {
            throw new FieldValidationException("awardedMarks", "Marks must be between 0 and " + q.marks().stripTrailingZeros().toPlainString() + ", with at most 2 decimals");
        }
        String comment = req.comment() == null || req.comment().isBlank() ? null : req.comment().trim();
        if (comment != null && comment.length() > 2000) throw new FieldValidationException("comment", "The comment must be at most 2000 characters");
        AttemptAnswer row = answers.findByAttemptIdAndQuestionId(attemptId, questionId).orElseThrow(() -> new NotFoundException("Answer", questionId));
        Instant now = Instant.now();
        row.setAwardedMarks(marks.setScale(2, java.math.RoundingMode.UNNECESSARY));
        row.setEvaluatorComment(comment);
        row.setEvaluatedBy(scope.actor().author());
        row.setEvaluatedAt(now);
        answers.save(row);
        finalizer.recompute(a, now);
        attempts.save(a);
        audit.record(scope.actor().author(), a.getOrganisationId(), AuditAction.ATTEMPT_EVALUATED, "ATTEMPT", a.getId(),
                "quiz=" + a.getQuizId() + ", question=" + questionId + ", marks=" + row.getAwardedMarks().toPlainString());
        return detailOf(a, scope);
    }

    // ---------------------------------------------------------------- publishing

    /**
     * Publishes EVALUATED attempts of a quiz: the ones listed, or every one the caller may see when none are listed. Each
     * student gets one "result published" e-mail (a repeat can never queue a second one). Attempts that cannot be published
     * are reported in "skipped" and left as they are.
     */
    @Transactional
    public PublishResultsView publish(long quizId, List<Long> attemptIds) {
        Scope scope = scopes.current();
        Quiz quiz = requireQuiz(quizId, scope);
        boolean all = attemptIds == null || attemptIds.isEmpty();
        if (!all && attemptIds.size() > MAX_PUBLISH_IDS) throw new FieldValidationException("attemptIds", "Publish at most " + MAX_PUBLISH_IDS + " attempts at a time");
        Specification<QuizAttempt> base = Specification.<QuizAttempt>where(scopes.visible(scope)).and((root, query, cb) -> cb.equal(root.get("quizId"), quizId));
        Instant now = Instant.now();
        List<PublishResultsView.Skipped> skipped = new ArrayList<>();
        int published = 0;
        String link = publicBaseUrl + "/quizResults/";
        if (all) {
            long after = 0;
            while (true) {
                final long from = after;
                Specification<QuizAttempt> spec = base.and((root, query, cb) -> cb.and(cb.equal(root.get("status"), AttemptStatus.EVALUATED), cb.greaterThan(root.<Long>get("id"), from)));
                List<QuizAttempt> page = attempts.findBy(spec, q -> q.sortBy(Sort.by(Sort.Direction.ASC, "id")).limit(PUBLISH_PAGE).all());
                published += publishAll(page, quiz, scope, now, link);
                if (page.size() < PUBLISH_PAGE) break;
                after = page.get(page.size() - 1).getId();
            }
        } else {
            Set<Long> wanted = new LinkedHashSet<>(attemptIds);
            Specification<QuizAttempt> spec = base.and((root, query, cb) -> root.<Long>get("id").in(wanted));
            Map<Long, QuizAttempt> found = attempts.findBy(spec, q -> q.all()).stream().collect(Collectors.toMap(QuizAttempt::getId, Function.identity()));
            List<QuizAttempt> ready = new ArrayList<>();
            for (Long id : wanted) {
                QuizAttempt a = found.get(id);
                if (a == null) skipped.add(new PublishResultsView.Skipped(id, "NOT_FOUND"));
                else if (a.getStatus() == AttemptStatus.PUBLISHED) skipped.add(new PublishResultsView.Skipped(id, "ALREADY_PUBLISHED"));
                else if (a.getStatus() != AttemptStatus.EVALUATED) skipped.add(new PublishResultsView.Skipped(id, "NOT_EVALUATED"));
                else ready.add(a);
            }
            published = publishAll(ready, quiz, scope, now, link);
        }
        if (published > 0) {
            audit.record(scope.actor().author(), quiz.getOwnerOrganisationId(), AuditAction.RESULTS_PUBLISHED, "QUIZ", quizId,
                    "count=" + published + ", title=" + quiz.getTitle());
        }
        return new PublishResultsView(published, skipped);
    }

    private int publishAll(List<QuizAttempt> page, Quiz quiz, Scope scope, Instant now, String link) {
        if (page.isEmpty()) return 0;
        Map<Long, User> byId = users.findAllById(page.stream().map(QuizAttempt::getUserId).collect(Collectors.toSet())).stream()
                .collect(Collectors.toMap(User::getUserId, Function.identity()));
        AttemptFinalizer.Stamper stamper = finalizer.stamper(quiz, page.size());
        List<Runnable> mails = new ArrayList<>();
        for (QuizAttempt a : page) {
            finalizer.publish(a, quiz, scope.actor().author(), now, stamper);
            attempts.save(a);
            User u = byId.get(a.getUserId());
            if (u != null && u.isActive() && EmailService.isValidAddress(u.getEmail())) {
                String name = SpecSupport.hasText(u.getFirstName()) ? u.getFirstName().trim() : u.getUsername();
                mails.add(() -> emails.queue(new EmailRequest("result-published", Map.of("recipientName", name, "quizTitle", quiz.getTitle(), "resultsLink", link),
                        u.getEmail(), name, quiz.getOwnerOrganisationId(), scope.actor().author(), "result:" + a.getId())
                        // the result card PDF is built when the email is sent (and the link above stays in the email)
                        .withAttachments(List.of(EmailAttachmentRef.resultCard(a.getId(), "result-card-" + a.getVerificationCode() + ".pdf")))));
            }
        }
        // after the publishing has committed, and never able to undo it
        mail.queue("result-published", mails);
        return page.size();
    }

    // ---------------------------------------------------------------- helpers

    /** The quiz when it belongs to the caller's organisation, else a 404 (another organisation's quiz looks like a missing one). */
    private Quiz requireQuiz(long quizId, Scope scope) {
        return quizzes.findByQuizIdAndOwnerOrganisationId(quizId, scope.organisationId()).orElseThrow(() -> new NotFoundException("Quiz", quizId));
    }

    private Specification<QuizAttempt> visibleById(Scope scope, long attemptId) {
        return Specification.<QuizAttempt>where(scopes.visible(scope)).and((root, query, cb) -> cb.equal(root.get("id"), attemptId));
    }

    /** Name, username and (for college students) registration number of each user, for a page. */
    private Map<Long, StaffAttemptItem.StudentRef> students(Set<Long> userIds, long organisationId) {
        Map<Long, StaffAttemptItem.StudentRef> out = new HashMap<>();
        if (userIds.isEmpty()) return out;
        Map<Long, String> reg = new HashMap<>();
        for (Object[] r : memberships.registrationNosOf(organisationId, userIds)) if (r[1] != null) reg.put((Long) r[0], (String) r[1]);
        for (User u : users.findAllById(userIds)) {
            String name = ((u.getFirstName() == null ? "" : u.getFirstName()) + " " + (u.getLastName() == null ? "" : u.getLastName())).trim();
            out.put(u.getUserId(), new StaffAttemptItem.StudentRef(u.getUserId(), name.isEmpty() ? u.getUsername() : name, u.getUsername(), reg.get(u.getUserId())));
        }
        return out;
    }
}
