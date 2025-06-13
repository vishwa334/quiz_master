package com.project.quizmasterbackend.services;

import java.util.List;

import com.project.quizmasterbackend.models.Category;

public interface CategoryService {

    Category addCategory(Category category);

    List<Category> getCategories();

    Category getCategory(Long catId);

    Category updateCategory(Category category);

    void deleteCategory(Long categoryId);
}
