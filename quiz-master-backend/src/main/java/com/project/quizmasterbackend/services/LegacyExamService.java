package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizQuestion;
import com.project.quizmasterbackend.models.QuizResult;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import com.project.quizmasterbackend.support.LegacyScoring;
import com.project.quizmasterbackend.support.LegacyShapes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Marks of the old exam page. The questions and their correct options come from the question tables; each correct answer
 * scores the question's marks for this quiz (5 unless the quiz overrides it: the same as before). A submit first checks
 * that the caller may take the quiz (visibility or assignment, PUBLISHED, exam window, attempt limit, and 409
 * REQUIRES_EXAM_ENGINE for quizzes with other question types) and records the result in the same transaction, with the
 * quiz row locked when it has an attempt limit, so two quick submits cannot exceed it.
 */
@Service
public class LegacyExamService {

    private final QuizQuestionRepository links;
    private final QuestionRepository questions;
    private final QuizRepository quizzes;
    private final QuizResultRepository results;
    private final LegacyQuizAccess access;

    public LegacyExamService(QuizQuestionRepository links, QuestionRepository questions, QuizRepository quizzes,
                             QuizResultRepository results, LegacyQuizAccess access) {
        this.links = links;
        this.questions = questions;
        this.quizzes = quizzes;
        this.results = results;
        this.access = access;
    }

    /** Scores and records one attempt of the signed-in user (404 when the quiz is not theirs to see, 409 when they cannot take it now). */
    @Transactional
    public QuizResult submit(User user, long quizId, Map<String, String> answers) {
        Quiz quiz = quizzes.findById(quizId).orElse(null);
        access.require(quiz, quizId);
        if (quiz.getMaxAttempts() != null) quiz = quizzes.lockById(quizId).orElseThrow(() -> new NotFoundException("Quiz", quizId));
        access.requireTakeable(quiz, quizId, true);
        QuizResult result = new QuizResult();
        result.setUserId(user.getUserId());
        result.setQuiz(quiz);
        result.setTotalObtainedMarks(score(quizId, answers));
        final ZonedDateTime now = ZonedDateTime.now(ZoneId.of("Asia/Kolkata"));
        result.setAttemptDatetime(now.toLocalDate().toString() + " " + now.toLocalTime().toString().substring(0, 8));
        result.setAttemptedAt(now.toInstant()); // the real moment, used for "popular in the last 30 days"
        return results.save(result);
    }

    @Transactional(readOnly = true)
    public float score(long quizId, Map<String, String> answers) {
        List<QuizQuestion> ls = links.findByQuizIdOrderByPositionAscQuestionIdAsc(quizId);
        Map<Long, Question> byId = questions.findAllById(ls.stream().map(QuizQuestion::getQuestionId).toList()).stream()
                .collect(Collectors.toMap(Question::getQuesId, Function.identity()));
        List<LegacyScoring.Scorable> scorable = ls.stream().filter(l -> byId.containsKey(l.getQuestionId()))
                .filter(l -> LegacyShapes.compatible(byId.get(l.getQuestionId())))
                .map(l -> {
                    Question q = byId.get(l.getQuestionId());
                    BigDecimal marks = l.getMarksOverride() != null ? l.getMarksOverride() : q.getMarks();
                    return new LegacyScoring.Scorable(q.getQuesId(), marks, LegacyShapes.answerToken(q));
                }).toList();
        return LegacyScoring.score(scorable, answers).floatValue();
    }
}
