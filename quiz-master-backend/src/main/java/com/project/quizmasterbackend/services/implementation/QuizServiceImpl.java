package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.QuizResultRepository;
import com.project.quizmasterbackend.services.QuizService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class QuizServiceImpl implements QuizService {

    private final QuizRepository quizRepository;
    private final CategoryRepository categoryRepository;
    private final QuizResultRepository quizResultRepository;

    public QuizServiceImpl(QuizRepository quizRepository, CategoryRepository categoryRepository,
                           QuizResultRepository quizResultRepository) {
        this.quizRepository = quizRepository;
        this.categoryRepository = categoryRepository;
        this.quizResultRepository = quizResultRepository;
    }

    private Category resolveCategory(Category ref) {
        if (ref == null || ref.getCatId() == null) {
            throw new IllegalArgumentException("category.catId is required");
        }
        return categoryRepository.findById(ref.getCatId()).orElseThrow(() -> new NotFoundException("Category", ref.getCatId()));
    }

    @Override
    public Quiz addQuiz(Quiz quiz) {
        quiz.setQuizId(null);
        quiz.setCategory(resolveCategory(quiz.getCategory()));
        return quizRepository.save(quiz);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Quiz> getQuizzes() {
        return quizRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public Quiz getQuiz(Long quizId) {
        return quizRepository.findById(quizId).orElseThrow(() -> new NotFoundException("Quiz", quizId));
    }

    @Override
    public Quiz updateQuiz(Long quizId, Quiz changes) {
        Quiz existing = getQuiz(quizId);
        existing.setTitle(changes.getTitle());
        existing.setDescription(changes.getDescription());
        existing.setActive(changes.isActive());
        existing.setCategory(resolveCategory(changes.getCategory()));
        return quizRepository.save(existing);
    }

    @Override
    public void deleteQuiz(Long quizId) {
        Quiz existing = getQuiz(quizId);
        if (quizResultRepository.existsByQuiz(existing)) {
            throw new ConflictException("Quiz already has student results and cannot be deleted. Unpublish it instead.");
        }
        quizRepository.delete(existing);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Quiz> getQuizByCategory(Category category) {
        return quizRepository.findByCategory(category);
    }
}
