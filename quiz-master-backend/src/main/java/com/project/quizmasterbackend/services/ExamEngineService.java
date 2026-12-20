package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.AttemptSummaryView;
import com.project.quizmasterbackend.dto.AttemptView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ExamRequests;
import com.project.quizmasterbackend.dto.SavedAnswerView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AttemptAnswer;
import com.project.quizmasterbackend.models.AttemptEvent;
import com.project.quizmasterbackend.models.AttemptEventType;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuestionOption;
import com.project.quizmasterbackend.models.QuestionStatus;
import com.project.quizmasterbackend.models.QuestionType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.QuizQuestion;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.SubmitReason;
import com.project.quizmasterbackend.repository.AttemptAnswerRepository;
import com.project.quizmasterbackend.repository.AttemptEventRepository;
import com.project.quizmasterbackend.repository.CertificateRepository;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.support.AnswerRules;
import com.project.quizmasterbackend.support.AttemptRules;
import com.project.quizmasterbackend.support.AttemptViews;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.QuizAccessPolicy.Access;
import com.project.quizmasterbackend.tenant.QuizViewer;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The student side of the examination engine: start (or resume) an attempt, save answers, report integrity events, submit.
 * Rules that hold everywhere: the server clock decides every time; an attempt belongs to its student only (anyone else gets
 * a 404, like an attempt that does not exist); the questions are frozen in the attempt's snapshot when it starts; the student
 * never receives correct options, accepted answers or explanations; one row-level lock per attempt (and a per-student start
 * lock) keeps concurrent saves, submits and starts consistent.
 */
@Service
public class ExamEngineService {

    /** Integrity events kept as rows per attempt; further ones are only counted. */
    public static final int MAX_STORED_EVENTS = 500;
    public static final int MAX_EVENTS_PER_CALL = 50;
    public static final int MAX_ANSWERS_PER_CALL = 200;

    private static final SecureRandom RANDOM = new SecureRandom();

    private final QuizRepository quizzes;
    private final QuizQuestionRepository links;
    private final QuestionRepository questions;
    private final QuizAttemptRepository attempts;
    private final AttemptAnswerRepository answers;
    private final AttemptEventRepository events;
    private final AttemptJdbc jdbc;
    private final AttemptFinalizer finalizer;
    private final QuizAccessService access;
    private final CertificateRepository certificateRepository;

    public ExamEngineService(QuizRepository quizzes, QuizQuestionRepository links, QuestionRepository questions,
                             QuizAttemptRepository attempts, AttemptAnswerRepository answers, AttemptEventRepository events,
                             AttemptJdbc jdbc, AttemptFinalizer finalizer, QuizAccessService access,
                             CertificateRepository certificateRepository) {
        this.certificateRepository = certificateRepository;
        this.quizzes = quizzes;
        this.links = links;
        this.questions = questions;
        this.attempts = attempts;
        this.answers = answers;
        this.events = events;
        this.jdbc = jdbc;
        this.finalizer = finalizer;
        this.access = access;
    }

    // ---------------------------------------------------------------- start / resume

    /**
     * Starts an attempt, or resumes the running one (its timer never stopped). The same rules as the old exam page apply to a
     * new attempt: visibility or assignment (404 otherwise), PUBLISHED, exam window, attempt limit, payment. A running attempt
     * whose time already ran out is submitted first (it counts as an attempt), then a new one may start.
     */
    @Transactional
    public AttemptView start(long quizId) {
        QuizViewer viewer = viewer();
        Quiz quiz = quizzes.findById(quizId).orElse(null);
        access.requireView(quiz, quizId);
        Access acc = access.access(quiz);
        if (quiz.getStatus() != QuizStatus.PUBLISHED) {
            throw new ApiException(HttpStatus.CONFLICT, "QUIZ_NOT_PUBLISHED", "This quiz is not published.");
        }
        jdbc.lockStart(quizId, viewer.userId());
        Instant now = Instant.now();
        QuizAttempt running = settleRunning(quizId, viewer.userId(), now);
        if (running != null) {
            logEvents(running, List.of(new ExamRequests.EventInput(AttemptEventType.RESUMED, null)), now);
            return studentView(running, quiz, true, now);
        }
        access.requireVerifiedToStart(acc);
        access.requireCanTake(quiz, acc, false, false);
        QuizAttempt a = createAttempt(quiz, viewer.userId(), now, AttemptRules.deadline(now, quiz.getDurationMinutes(), quiz.getEndsAt()), true);
        return AttemptViews.student(a, quiz, List.of(), false, now);
    }

    /**
     * The student's running attempt of this quiz if its time has not run out; a running attempt past its deadline is
     * submitted here (reason AUTO_SERVER) and null is returned. The caller holds the start lock.
     */
    QuizAttempt settleRunning(long quizId, long userId, Instant now) {
        QuizAttempt running = attempts.lockRunning(quizId, userId).orElse(null);
        if (running == null) return null;
        if (!now.isAfter(running.getDeadlineAt())) return running;
        finalizer.submit(running, SubmitReason.AUTO_SERVER, now);
        return null;
    }

    /** Freezes the quiz's ACTIVE questions into a new running attempt (shuffled per student when the quiz shuffles). */
    QuizAttempt createAttempt(Quiz quiz, long userId, Instant now, Instant deadline, boolean shuffle) {
        List<QuizQuestion> ls = links.findByQuizIdOrderByPositionAscQuestionIdAsc(quiz.getQuizId());
        Map<Long, Question> byId = questions.findAllById(ls.stream().map(QuizQuestion::getQuestionId).toList()).stream()
                .collect(Collectors.toMap(Question::getQuesId, Function.identity()));
        List<ExamSnapshot.Q> qs = new ArrayList<>();
        for (QuizQuestion l : ls) {
            Question q = byId.get(l.getQuestionId());
            if (q == null || q.getStatus() != QuestionStatus.ACTIVE) continue;
            BigDecimal marks = l.getMarksOverride() != null ? l.getMarksOverride() : q.getMarks();
            List<ExamSnapshot.Opt> options = new ArrayList<>();
            for (QuestionOption o : q.getOptions()) options.add(new ExamSnapshot.Opt(o.getId(), o.getPosition(), o.getText(), o.isCorrect()));
            List<ExamSnapshot.Accepted> accepted = q.getAcceptedAnswers().stream()
                    .map(x -> new ExamSnapshot.Accepted(x.getAnswer(), x.isCaseSensitive())).toList();
            qs.add(new ExamSnapshot.Q(q.getQuesId(), q.getType(), q.getContent(), q.getImageKey(), marks, q.getNegativeMarks(),
                    q.getExplanation(), options, accepted));
        }
        if (qs.isEmpty()) throw new ApiException(HttpStatus.CONFLICT, "QUIZ_EMPTY", "This quiz has no questions yet.");

        List<Long> order = new ArrayList<>(qs.stream().map(ExamSnapshot.Q::id).toList());
        if (shuffle && quiz.isShuffleQuestions()) Collections.shuffle(order, RANDOM);
        Map<String, List<Long>> optionOrder = new LinkedHashMap<>();
        for (ExamSnapshot.Q q : qs) {
            if (q.options().isEmpty()) continue;
            List<Long> ids = new ArrayList<>(q.options().stream().map(ExamSnapshot.Opt::id).toList());
            boolean shuffleable = q.type() == QuestionType.SINGLE_CHOICE || q.type() == QuestionType.MULTIPLE_CHOICE;
            if (shuffle && quiz.isShuffleOptions() && shuffleable) Collections.shuffle(ids, RANDOM);
            optionOrder.put(String.valueOf(q.id()), ids);
        }

        QuizAttempt a = new QuizAttempt();
        a.setQuizId(quiz.getQuizId());
        a.setUserId(userId);
        a.setOrganisationId(quiz.getOwnerOrganisationId());
        a.setAttemptNo(attempts.maxAttemptNo(quiz.getQuizId(), userId) + 1);
        a.setStartedAt(now);
        a.setDeadlineAt(deadline);
        a.setQuestionOrder(order);
        a.setOptionOrder(optionOrder);
        a.setSnapshot(new ExamSnapshot(quiz.isNegativeMarking(), quiz.getPassMarks(), qs));
        return attempts.saveAndFlush(a);
    }

    // ---------------------------------------------------------------- read

    /** The student's own attempt: the exam payload while IN_PROGRESS (resume), otherwise its status and, once PUBLISHED, its result. */
    @Transactional(readOnly = true)
    public AttemptView get(long attemptId) {
        QuizAttempt a = attempts.findById(attemptId).filter(x -> x.getUserId() == viewer().userId()).orElseThrow(() -> new NotFoundException("Attempt", attemptId));
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        return studentView(a, quiz, false, Instant.now());
    }

    /** The student's attempts, newest first, cursor-paged. A score is shown only for PUBLISHED results. */
    @Transactional(readOnly = true)
    public CursorPage<AttemptSummaryView> mine(Long cursor, int limit) {
        long userId = viewer().userId();
        List<QuizAttempt> rows = CursorPaging.fetch(attempts, (root, query, cb) -> cb.equal(root.get("userId"), userId), cursor, limit);
        return CursorPaging.page(rows, limit, QuizAttempt::getId, page -> {
            Map<Long, Quiz> byId = quizzes.findAllById(page.stream().map(QuizAttempt::getQuizId).collect(Collectors.toSet())).stream()
                    .collect(Collectors.toMap(Quiz::getQuizId, Function.identity()));
            Map<Long, Long> certificates = certificateRepository.findIssuedByAttemptIds(page.stream().map(QuizAttempt::getId).toList()).stream()
                    .collect(Collectors.toMap(c -> c.getAttemptId(), c -> c.getId(), (x, y) -> x));
            return page.stream().map(a -> AttemptViews.summary(a, byId.get(a.getQuizId()), certificates.get(a.getId()))).toList();
        });
    }

    // ---------------------------------------------------------------- answers

    /** Saves (replaces) the answer of one question. Idempotent. 409 ATTEMPT_CLOSED once submitted or past the deadline. */
    @Transactional
    public SavedAnswerView save(long attemptId, long questionId, ExamRequests.AnswerRequest req) {
        if (req == null) throw new FieldValidationException("body", "Send the answer");
        jdbc.relaxDurabilityForAutosave();
        QuizAttempt a = ownRunning(attemptId);
        ExamSnapshot.Q q = question(a, questionId);
        AnswerRules.Clean c = AnswerRules.clean(q, req.selectedOptionIds(), req.textAnswer(), "");
        Instant now = Instant.now();
        jdbc.upsert(a.getId(), List.of(row(questionId, c, req.markedForReview(), req.visited())), now);
        return new SavedAnswerView(1, now, now, a.getDeadlineAt());
    }

    /** Saves up to 200 answers at once (the offline catch-up); all are checked first, then all are saved. */
    @Transactional
    public SavedAnswerView saveBatch(long attemptId, ExamRequests.BatchRequest req) {
        if (req == null || req.answers() == null || req.answers().isEmpty()) throw new FieldValidationException("answers", "Send at least one answer");
        if (req.answers().size() > MAX_ANSWERS_PER_CALL) throw new FieldValidationException("answers", "Send at most " + MAX_ANSWERS_PER_CALL + " answers at a time");
        jdbc.relaxDurabilityForAutosave();
        QuizAttempt a = ownRunning(attemptId);
        Map<Long, AttemptJdbc.AnswerRow> rows = new LinkedHashMap<>(); // the last entry for a question wins
        int i = 0;
        for (ExamRequests.BatchAnswer b : req.answers()) {
            String prefix = "answers[" + i++ + "].";
            if (b == null || b.questionId() == null) throw new FieldValidationException(prefix + "questionId", "Send the question id");
            ExamSnapshot.Q q = question(a, b.questionId());
            AnswerRules.Clean c = AnswerRules.clean(q, b.selectedOptionIds(), b.textAnswer(), prefix);
            rows.put(b.questionId(), row(b.questionId(), c, b.markedForReview(), b.visited()));
        }
        Instant now = Instant.now();
        jdbc.upsert(a.getId(), new ArrayList<>(rows.values()), now);
        return new SavedAnswerView(rows.size(), now, now, a.getDeadlineAt());
    }

    private static AttemptJdbc.AnswerRow row(long questionId, AnswerRules.Clean c, Boolean marked, Boolean visited) {
        return new AttemptJdbc.AnswerRow(questionId, c.selectedOptionIds(), c.text(), Boolean.TRUE.equals(marked),
                Boolean.TRUE.equals(visited) || !c.blank());
    }

    // ---------------------------------------------------------------- events

    /** Records up to 50 integrity events with the server clock; the first 500 per attempt are kept as rows, the rest only counted. */
    @Transactional
    public void recordEvents(long attemptId, ExamRequests.EventsRequest req) {
        if (req == null || req.events() == null || req.events().isEmpty()) throw new FieldValidationException("events", "Send at least one event");
        if (req.events().size() > MAX_EVENTS_PER_CALL) throw new FieldValidationException("events", "Send at most " + MAX_EVENTS_PER_CALL + " events at a time");
        for (ExamRequests.EventInput e : req.events()) if (e == null || e.type() == null) throw new FieldValidationException("events", "Every event needs a type");
        QuizAttempt a = ownRunning(attemptId, false);
        logEvents(a, req.events(), Instant.now());
    }

    private void logEvents(QuizAttempt a, List<ExamRequests.EventInput> in, Instant now) {
        int stored = Math.min(a.getEventCount(), MAX_STORED_EVENTS);
        List<AttemptEvent> rows = new ArrayList<>();
        for (ExamRequests.EventInput e : in) {
            String details = e.details() == null || e.details().isBlank() ? null
                    : e.details().length() > 500 ? e.details().substring(0, 500) : e.details();
            if (details != null) details = details.replace("\u0000", "");
            if (stored < MAX_STORED_EVENTS) {
                rows.add(new AttemptEvent(a.getId(), e.type(), now, details));
                stored++;
            }
            a.setEventCount(a.getEventCount() + 1);
            if (e.type().integrity()) a.setIntegrityCount(a.getIntegrityCount() + 1);
        }
        if (!rows.isEmpty()) events.saveAll(rows);
        attempts.save(a);
    }

    // ---------------------------------------------------------------- submit

    /** Submits the attempt (marks it). Submitting twice returns the same outcome. Past the deadline the reason is TIME_UP. */
    @Transactional
    public AttemptView submit(long attemptId) {
        QuizAttempt a = ownLocked(attemptId);
        Quiz quiz = quizzes.findById(a.getQuizId()).orElseThrow(() -> new NotFoundException("Quiz", a.getQuizId()));
        Instant now = Instant.now();
        if (a.running()) finalizer.submit(a, now.isAfter(a.getDeadlineAt()) ? SubmitReason.TIME_UP : SubmitReason.MANUAL, now);
        return studentView(a, quiz, false, now);
    }

    /** The auto-submit job: closes a running attempt whose deadline is before the cutoff (reason AUTO_SERVER). False when there was nothing to do. */
    @Transactional
    public boolean autoSubmit(long attemptId, Instant cutoff) {
        QuizAttempt a = attempts.lockById(attemptId).orElse(null);
        if (a == null || !a.running() || !a.getDeadlineAt().isBefore(cutoff)) return false;
        finalizer.submit(a, SubmitReason.AUTO_SERVER, Instant.now());
        return true;
    }

    // ---------------------------------------------------------------- helpers

    private AttemptView studentView(QuizAttempt a, Quiz quiz, boolean resumed, Instant now) {
        List<AttemptAnswer> saved = a.running() ? answers.findByAttemptId(a.getId()) : List.of();
        return AttemptViews.student(a, quiz, saved, resumed, now);
    }

    private QuizViewer viewer() {
        QuizViewer v = access.viewer();
        if (v == null) throw new AccessDeniedException("Not authenticated");
        return v;
    }

    /** The caller's own attempt, locked; anyone else's (or a missing one) is a 404. */
    private QuizAttempt ownLocked(long attemptId) {
        long userId = viewer().userId();
        QuizAttempt a = attempts.lockById(attemptId).orElse(null);
        if (a == null || a.getUserId() != userId) throw new NotFoundException("Attempt", attemptId);
        return a;
    }

    private QuizAttempt ownRunning(long attemptId) {
        return ownRunning(attemptId, true);
    }

    /** @param checkDeadline true for saving answers (refused after the deadline plus the save grace); events are accepted while the attempt runs */
    private QuizAttempt ownRunning(long attemptId, boolean checkDeadline) {
        QuizAttempt a = ownLocked(attemptId);
        if (!a.running() || (checkDeadline && !AttemptRules.acceptsSave(a.getDeadlineAt(), Instant.now()))) {
            throw new ApiException(HttpStatus.CONFLICT, "ATTEMPT_CLOSED", "This attempt is closed; answers can no longer be saved.");
        }
        return a;
    }

    private static ExamSnapshot.Q question(QuizAttempt a, long questionId) {
        return a.getSnapshot().questions().stream().filter(q -> q.id() == questionId).findFirst()
                .orElseThrow(() -> new NotFoundException("Question", questionId));
    }
}
