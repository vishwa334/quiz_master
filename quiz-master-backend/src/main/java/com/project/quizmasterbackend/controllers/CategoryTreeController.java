package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CategoryNodeView;
import com.project.quizmasterbackend.dto.CategoryRequest;
import com.project.quizmasterbackend.services.CategoryTreeService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * The shared subject tree. Any logged-in user reads the active tree; only the platform admin changes it
 * (and sees archived subjects). The old /api/category endpoints keep working on the top level.
 */
@RestController
public class CategoryTreeController {

    private static final String ADMIN = "hasAuthority('ADMIN')";

    private final CategoryTreeService categories;

    public CategoryTreeController(CategoryTreeService categories) {
        this.categories = categories;
    }

    /** Active subject tree; public so logged-out visitors can filter Explore (names only, no private data). */
    @GetMapping("/api/categories/tree")
    public List<CategoryNodeView> tree() {
        return categories.tree(false);
    }

    @GetMapping("/api/admin/categories/tree")
    @PreAuthorize(ADMIN)
    public List<CategoryNodeView> adminTree() {
        return categories.tree(true);
    }

    @PostMapping("/api/admin/categories")
    @PreAuthorize(ADMIN)
    public CategoryNodeView create(@Valid @RequestBody CategoryRequest request) {
        return categories.create(request);
    }

    @PutMapping("/api/admin/categories/{id}")
    @PreAuthorize(ADMIN)
    public CategoryNodeView update(@PathVariable long id, @Valid @RequestBody CategoryRequest request) {
        return categories.update(id, request);
    }

    @PostMapping("/api/admin/categories/{id}/archive")
    @PreAuthorize(ADMIN)
    public CategoryNodeView archive(@PathVariable long id) {
        return categories.archive(id);
    }

    @PostMapping("/api/admin/categories/{id}/restore")
    @PreAuthorize(ADMIN)
    public CategoryNodeView restore(@PathVariable long id) {
        return categories.restore(id);
    }
}
