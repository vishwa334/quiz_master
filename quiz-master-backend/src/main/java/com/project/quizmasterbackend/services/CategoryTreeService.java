package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CategoryNodeView;
import com.project.quizmasterbackend.dto.CategoryRequest;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CategoryStatus;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.support.QuizSlugs;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The subject tree shared by every organisation: a subject (top level) with subcategories below it, two levels at most.
 * Only the platform admin changes it. Archiving a subject archives its subcategories; restoring needs an active parent.
 */
@Service
public class CategoryTreeService {

    private final CategoryRepository categories;
    private final AuditService audit;
    private final QuizActors actors;

    public CategoryTreeService(CategoryRepository categories, AuditService audit, QuizActors actors) {
        this.categories = categories;
        this.audit = audit;
        this.actors = actors;
    }

    /** Active subjects with their active subcategories; the admin view can include archived ones. */
    @Transactional(readOnly = true)
    public List<CategoryNodeView> tree(boolean includeArchived) {
        List<Category> all = categories.findAllOrdered(includeArchived);
        Map<Long, List<CategoryNodeView>> childrenOf = new LinkedHashMap<>();
        List<Category> roots = new ArrayList<>();
        for (Category c : all) {
            if (c.getParentId() == null) roots.add(c);
            else childrenOf.computeIfAbsent(c.getParentId(), k -> new ArrayList<>()).add(CategoryNodeView.of(c, List.of()));
        }
        return roots.stream().map(r -> CategoryNodeView.of(r, childrenOf.getOrDefault(r.getCatId(), List.of()))).toList();
    }

    @Transactional
    public CategoryNodeView create(CategoryRequest req) {
        QuizActor actor = actors.current();
        Long parentId = req.parentId();
        if (parentId != null) {
            Category parent = categories.findById(parentId).orElseThrow(() -> new NotFoundException("Category", parentId));
            if (parent.getParentId() != null) throw new FieldValidationException("parentId", "Subcategories can only go under a subject (two levels at most)");
            if (parent.getStatus() != CategoryStatus.ACTIVE) throw new FieldValidationException("parentId", "The subject is archived");
        }
        Category c = new Category();
        c.setTitle(req.title().trim());
        c.setDescription(blankToNull(req.description()));
        c.setParentId(parentId);
        c.setSortOrder(req.sortOrder() == null ? 0 : req.sortOrder());
        c.setSlug(req.slug() != null ? requireFreeSlug(parentId, req.slug(), -1)
                : QuizSlugs.unique(c.getTitle(), "subject", s -> categories.slugTaken(parentId, s, -1)));
        categories.save(c);
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_CREATED, "CATEGORY", c.getCatId(),
                "title=" + c.getTitle() + (parentId == null ? "" : ", parent=" + parentId));
        return CategoryNodeView.of(c, List.of());
    }

    @Transactional
    public CategoryNodeView update(long id, CategoryRequest req) {
        QuizActor actor = actors.current();
        Category c = find(id);
        c.setTitle(req.title().trim());
        c.setDescription(blankToNull(req.description()));
        if (req.sortOrder() != null) c.setSortOrder(req.sortOrder());
        if (req.slug() != null && !req.slug().equals(c.getSlug())) c.setSlug(requireFreeSlug(c.getParentId(), req.slug(), id));
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_UPDATED, "CATEGORY", id, "title=" + c.getTitle());
        return CategoryNodeView.of(c, List.of());
    }

    @Transactional
    public CategoryNodeView archive(long id) {
        QuizActor actor = actors.current();
        Category c = find(id);
        if (c.getStatus() == CategoryStatus.ARCHIVED) return CategoryNodeView.of(c, List.of());
        c.setStatus(CategoryStatus.ARCHIVED);
        int children = 0;
        for (Category child : categories.findByParentId(id)) {
            if (child.getStatus() == CategoryStatus.ACTIVE) {
                child.setStatus(CategoryStatus.ARCHIVED);
                children++;
            }
        }
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_ARCHIVED, "CATEGORY", id,
                "title=" + c.getTitle() + ", subcategories=" + children);
        return CategoryNodeView.of(c, List.of());
    }

    @Transactional
    public CategoryNodeView restore(long id) {
        QuizActor actor = actors.current();
        Category c = find(id);
        if (c.getStatus() == CategoryStatus.ACTIVE) return CategoryNodeView.of(c, List.of());
        if (c.getParentId() != null && categories.findById(c.getParentId()).map(Category::getStatus).orElse(CategoryStatus.ARCHIVED) != CategoryStatus.ACTIVE) {
            throw new ApiException(HttpStatus.CONFLICT, "PARENT_ARCHIVED", "Restore the subject first");
        }
        c.setStatus(CategoryStatus.ACTIVE);
        audit.record(actor.author(), actor.organisationId(), AuditAction.CATEGORY_RESTORED, "CATEGORY", id, "title=" + c.getTitle());
        return CategoryNodeView.of(c, List.of());
    }

    /** An ACTIVE category the caller may pick for a quiz or question; null id means "none". */
    @Transactional(readOnly = true)
    public Category requireActive(Long id) {
        if (id == null) return null;
        Category c = categories.findById(id).filter(x -> x.getStatus() == CategoryStatus.ACTIVE)
                .orElseThrow(() -> new FieldValidationException("categoryId", "Choose a category from the list"));
        return c;
    }

    private Category find(long id) {
        return categories.findById(id).orElseThrow(() -> new NotFoundException("Category", id));
    }

    private String requireFreeSlug(Long parentId, String slug, long exceptId) {
        if (categories.slugTaken(parentId, slug, exceptId)) throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "This link name is already used");
        return slug;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
