package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.models.Category;

import java.util.List;

public interface CategoryService {
    Category addCategory(Category category);
    List<Category> getCategories();
    /** @throws com.project.quizmasterbackend.exceptions.NotFoundException if missing */
    Category getCategory(Long catId);
    Category updateCategory(Long catId, Category changes);
    void deleteCategory(Long categoryId);
}
