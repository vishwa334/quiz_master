package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.services.CategoryService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@Transactional
public class CategoryServiceImpl implements CategoryService {

    private final CategoryRepository categoryRepository;
    private final QuizRepository quizRepository;

    public CategoryServiceImpl(CategoryRepository categoryRepository, QuizRepository quizRepository) {
        this.categoryRepository = categoryRepository;
        this.quizRepository = quizRepository;
    }

    @Override
    public Category addCategory(Category category) {
        category.setCatId(null); // always a new row
        return categoryRepository.save(category);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Category> getCategories() {
        return categoryRepository.findAll();
    }

    @Override
    @Transactional(readOnly = true)
    public Category getCategory(Long catId) {
        return categoryRepository.findById(catId).orElseThrow(() -> new NotFoundException("Category", catId));
    }

    @Override
    public Category updateCategory(Long catId, Category changes) {
        Category existing = getCategory(catId);
        existing.setTitle(changes.getTitle());
        existing.setDescription(changes.getDescription());
        return categoryRepository.save(existing);
    }

    @Override
    public void deleteCategory(Long categoryId) {
        Category existing = getCategory(categoryId);
        if (quizRepository.existsByCategory(existing)) {
            throw new ConflictException("Category still has quizzes. Move or delete its quizzes first.");
        }
        categoryRepository.delete(existing);
    }
}
