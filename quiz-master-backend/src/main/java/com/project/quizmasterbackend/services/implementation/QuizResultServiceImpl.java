package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.models.QuizResult;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import com.project.quizmasterbackend.services.QuizResultService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class QuizResultServiceImpl implements QuizResultService {

    private final QuizResultRepository quizResultRepository;

    public QuizResultServiceImpl(QuizResultRepository quizResultRepository) {
        this.quizResultRepository = quizResultRepository;
    }

    @Override
    public QuizResult addQuizResult(QuizResult quizResult) {
        return quizResultRepository.save(quizResult);
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuizResult> getQuizResults() {
        return quizResultRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuizResult> getQuizResultsByUser(Long userId) {
        return quizResultRepository.findByUserId(userId);
    }

    @Override
    @Transactional(readOnly = true)
    public CursorPage<QuizResult> getQuizResultsPage(Long cursor, int limit) {
        // Fetch one extra row to know whether another page exists.
        PageRequest page = PageRequest.of(0, limit + 1);
        List<QuizResult> rows = cursor == null
                ? quizResultRepository.findAllByOrderByQuizResIdDesc(page)
                : quizResultRepository.findByQuizResIdLessThanOrderByQuizResIdDesc(cursor, page);
        boolean more = rows.size() > limit;
        List<QuizResult> items = more ? rows.subList(0, limit) : rows;
        Long next = more ? items.get(items.size() - 1).getQuizResId() : null;
        return new CursorPage<>(items, next);
    }
}
