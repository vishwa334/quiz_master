package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.ExamSnapshot;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizAttempt;
import com.project.quizmasterbackend.models.QuizResult;
import com.project.quizmasterbackend.models.SubmitReason;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The old exam page's submit, kept for compatibility and routed through the exam engine: the answers ("option1".."option4" per
 * question id) become an attempt that is created, marked from its frozen snapshot and published in one go, and the same
 * result row the old endpoints always returned is recorded. A submit first checks that the caller may take the quiz
 * (visibility or assignment, PUBLISHED, exam window, attempt limit, and 409 REQUIRES_EXAM_ENGINE for quizzes with other
 * question types or that hold their results) under the per-student lock, so two quick submits cannot exceed the limit.
 * Marks follow the engine: each correct answer scores the question's marks for this quiz (5 unless overridden), and a wrong
 * answer costs the question's negative marks when the quiz has negative marking.
 */
@Service
public class LegacyExamService {

    private static final Pattern TOKEN = Pattern.compile("option([1-4])");

    private final QuizRepository quizzes;
    private final QuizResultRepository results;
    private final QuizAttemptRepository attempts;
    private final LegacyQuizAccess access;
    private final ExamEngineService engine;
    private final AttemptJdbc jdbc;
    private final AttemptFinalizer finalizer;

    public LegacyExamService(QuizRepository quizzes, QuizResultRepository results, QuizAttemptRepository attempts, LegacyQuizAccess access,
                             ExamEngineService engine, AttemptJdbc jdbc, AttemptFinalizer finalizer) {
        this.quizzes = quizzes;
        this.results = results;
        this.attempts = attempts;
        this.access = access;
        this.engine = engine;
        this.jdbc = jdbc;
        this.finalizer = finalizer;
    }

    /** Scores and records one attempt of the signed-in user (404 when the quiz is not theirs to see, 409 when they cannot take it now). */
    @Transactional
    public QuizResult submit(User user, long quizId, Map<String, String> answers) {
        Quiz quiz = quizzes.findById(quizId).orElse(null);
        access.require(quiz, quizId);
        jdbc.lockStart(quizId, user.getUserId());
        Instant now = Instant.now();
        if (engine.settleRunning(quizId, user.getUserId(), now) != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ATTEMPT_IN_PROGRESS", "You have an attempt in progress for this quiz. Finish it first.");
        }
        access.requireTakeable(quiz, quizId, true);
        QuizAttempt attempt = engine.createAttempt(quiz, user.getUserId(), now, now, false);
        jdbc.upsert(attempt.getId(), rows(attempt, answers), now);
        finalizer.submit(attempt, SubmitReason.MANUAL, now);
        attempts.save(attempt);
        return results.findById(attempt.getLegacyResultId()).orElseThrow(() -> new NotFoundException("Result", attempt.getLegacyResultId()));
    }

    /** "option3" for question 12 becomes the id of the option at position 3 of question 12 in the attempt's snapshot. */
    private static List<AttemptJdbc.AnswerRow> rows(QuizAttempt attempt, Map<String, String> answers) {
        List<AttemptJdbc.AnswerRow> out = new ArrayList<>();
        if (answers == null) return out;
        Map<Long, ExamSnapshot.Q> byId = new HashMap<>();
        attempt.getSnapshot().questions().forEach(q -> byId.put(q.id(), q));
        for (Map.Entry<String, String> e : answers.entrySet()) {
            Long qid;
            try {
                qid = Long.valueOf(e.getKey());
            } catch (NumberFormatException ex) {
                continue;
            }
            ExamSnapshot.Q q = byId.get(qid);
            Matcher m = e.getValue() == null ? null : TOKEN.matcher(e.getValue());
            if (q == null || m == null || !m.matches() || !q.type().hasOptions()) continue;
            int position = Integer.parseInt(m.group(1));
            q.options().stream().filter(o -> o.position() == position).findFirst()
                    .ifPresent(o -> out.add(new AttemptJdbc.AnswerRow(qid, List.of(o.id()), null, false, true)));
        }
        return out;
    }
}
