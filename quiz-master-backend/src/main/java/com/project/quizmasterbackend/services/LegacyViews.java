package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.LegacyQuizView;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the old quiz JSON for a whole list at once (one query for all question counts). Call inside a transaction. */
@Component
public class LegacyViews {

    private final QuizQuestionRepository links;
    private final QuizAttemptRepository attemptRepository;
    private final QuizAccessService access;

    public LegacyViews(QuizQuestionRepository links, QuizAttemptRepository attemptRepository, QuizAccessService access) {
        this.links = links;
        this.attemptRepository = attemptRepository;
        this.access = access;
    }

    public List<LegacyQuizView> quizzes(List<Quiz> list) {
        if (list.isEmpty()) return List.of();
        List<Long> ids = list.stream().map(Quiz::getQuizId).toList();
        Map<Long, Integer> counts = new HashMap<>();
        Map<Long, BigDecimal> marks = new HashMap<>();
        for (Object[] row : links.activeStatsOf(ids)) {
            counts.put((Long) row[0], ((Long) row[1]).intValue());
            marks.put((Long) row[0], (BigDecimal) row[2]);
        }
        var viewer = access.viewer();
        Map<Long, Long> attempts = new HashMap<>();
        if (viewer != null) for (Object[] row : attemptRepository.attemptsOf(viewer.userId(), ids)) attempts.put((Long) row[0], (Long) row[1]);
        return list.stream().map(q -> new LegacyQuizView(q.getQuizId(), q.getTitle(), q.getDescription(), q.isActive(),
                counts.getOrDefault(q.getQuizId(), 0), q.getCategory(), marks.getOrDefault(q.getQuizId(), BigDecimal.ZERO),
                q.getDurationMinutes(), q.getInstructions(), q.getMaxAttempts(), q.getPassMarks(), q.getStartsAt(), q.getEndsAt(),
                viewer == null ? null : attempts.getOrDefault(q.getQuizId(), 0L))).toList();
    }

    public LegacyQuizView quiz(Quiz q) {
        return quizzes(List.of(q)).get(0);
    }
}
