package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CategoryStatus;

import java.util.List;

/** A subject (top level) with its subcategories (children), or a subcategory (no children). */
public record CategoryNodeView(Long id, String title, String description, String slug, Long parentId, int sortOrder,
                               CategoryStatus status, List<CategoryNodeView> children) {

    public static CategoryNodeView of(Category c, List<CategoryNodeView> children) {
        return new CategoryNodeView(c.getCatId(), c.getTitle(), c.getDescription(), c.getSlug(), c.getParentId(),
                c.getSortOrder(), c.getStatus(), children);
    }
}
