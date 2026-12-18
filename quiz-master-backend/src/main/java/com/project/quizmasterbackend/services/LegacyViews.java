package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.LegacyQuizView;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Builds the old quiz JSON for a whole list at once (one query for all question counts). Call inside a transaction. */
@Component
public class LegacyViews {

    private final QuizQuestionRepository links;

    public LegacyViews(QuizQuestionRepository links) {
        this.links = links;
    }

    public List<LegacyQuizView> quizzes(List<Quiz> list) {
        if (list.isEmpty()) return List.of();
        Map<Long, Integer> counts = new HashMap<>();
        for (Object[] row : links.activeStatsOf(list.stream().map(Quiz::getQuizId).toList())) counts.put((Long) row[0], ((Long) row[1]).intValue());
        return list.stream().map(q -> new LegacyQuizView(q.getQuizId(), q.getTitle(), q.getDescription(), q.isActive(),
                counts.getOrDefault(q.getQuizId(), 0), q.getCategory())).toList();
    }

    public LegacyQuizView quiz(Quiz q) {
        return quizzes(List.of(q)).get(0);
    }
}
