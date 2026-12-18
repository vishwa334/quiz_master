package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Question;
import com.project.quizmasterbackend.models.QuizQuestion;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.support.LegacyScoring;
import com.project.quizmasterbackend.support.LegacyShapes;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Marks of the old exam page. The questions and their correct options come from the question tables; each correct answer
 * scores the question's marks for this quiz (5 unless the quiz overrides it: the same as before). Piece 6c adds the
 * REQUIRES_EXAM_ENGINE check for quizzes with other question types.
 */
@Service
public class LegacyExamService {

    private final QuizQuestionRepository links;
    private final QuestionRepository questions;

    public LegacyExamService(QuizQuestionRepository links, QuestionRepository questions) {
        this.links = links;
        this.questions = questions;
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
