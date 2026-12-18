package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CategoryStatus;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.QuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.CategoryService;
import com.project.quizmasterbackend.support.QuizSlugs;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** The old /api/category endpoints: they work on the top-level subjects (the tree has its own endpoints). */
@Service
@Transactional
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final QuizRepository quizRepository;
    private final QuestionRepository questionRepository;
    private final AuditService audit;
    private final QuizActors actors;

    public CategoryServiceImpl(CategoryRepository categoryRepository, QuizRepository quizRepository,
                               QuestionRepository questionRepository, AuditService audit, QuizActors actors) {
        this.categoryRepository = categoryRepository;
        this.quizRepository = quizRepository;
        this.questionRepository = questionRepository;
        this.audit = audit;
        this.actors = actors;
    }

    @Override
    public Category addCategory(Category category) {
        QuizActor actor = actors.platform();
        category.setCatId(null); // always a new row
        category.setParentId(null);
        category.setStatus(CategoryStatus.ACTIVE);
        category.setSortOrder(0);
        category.setSlug(QuizSlugs.unique(category.getTitle(), "subject", s -> categoryRepository.slugTaken(null, s, -1)));
        Category saved = categoryRepository.save(category);
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_CREATED, "CATEGORY", saved.getCatId(), "title=" + saved.getTitle() + ", legacy");
        return saved;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Category> getCategories() {
        return categoryRepository.findTopLevel(CategoryStatus.ACTIVE);
    }

    @Override
    @Transactional(readOnly = true)
    public Category getCategory(Long catId) {
        return categoryRepository.findById(catId).orElseThrow(() -> new NotFoundException("Category", catId));
    }

    @Override
    public Category updateCategory(Long catId, Category changes) {
        QuizActor actor = actors.platform();
        Category existing = getCategory(catId);
        existing.setTitle(changes.getTitle());
        existing.setDescription(changes.getDescription());
        Category saved = categoryRepository.save(existing);
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_UPDATED, "CATEGORY", catId, "title=" + saved.getTitle() + ", legacy");
        return saved;
    }

    @Override
    public void deleteCategory(Long categoryId) {
        QuizActor actor = actors.platform();
        Category existing = getCategory(categoryId);
        if (quizRepository.existsByCategory(existing)) {
            throw new ConflictException("Category still has quizzes. Move or delete its quizzes first.");
        }
        if (categoryRepository.existsByParentId(categoryId) || questionRepository.existsByCategoryId(categoryId)) {
            throw new ConflictException("Category still has subcategories or questions. Move or archive them first.");
        }
        categoryRepository.delete(existing);
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_ARCHIVED, "CATEGORY", categoryId, "deleted, legacy");
    }
}
