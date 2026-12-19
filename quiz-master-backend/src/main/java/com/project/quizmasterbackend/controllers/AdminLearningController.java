package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ReasonRequest;
import com.project.quizmasterbackend.learning.LearningDtos;
import com.project.quizmasterbackend.learning.LearningKind;
import com.project.quizmasterbackend.learning.LearningOwnerType;
import com.project.quizmasterbackend.learning.LearningReviewService;
import com.project.quizmasterbackend.learning.LearningSettings;
import com.project.quizmasterbackend.learning.LearningStatus;
import com.project.quizmasterbackend.learning.LearningVisibility;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Platform admin: the learning review queue, take-downs, the list of every item and the learning settings. */
@RestController
@RequestMapping("/api/admin/learning")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminLearningController {

    private final LearningReviewService review;
    private final LearningSettings settings;
    private final TenantLookup lookup;

    public AdminLearningController(LearningReviewService review, LearningSettings settings, TenantLookup lookup) {
        this.review = review;
        this.settings = settings;
        this.lookup = lookup;
    }

    /** Submissions waiting for a decision, oldest first. cursor is opaque: pass back nextCursor unchanged. */
    @GetMapping("/review")
    public LearningDtos.ReviewPage queue(@RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        return review.queue(cursor == null || cursor.isBlank() ? null : cursor.trim(), CursorPaging.limit(limit));
    }

    @GetMapping("/items")
    public CursorPage<LearningDtos.ItemView> list(@RequestParam(required = false) LearningKind kind,
                                                  @RequestParam(required = false) LearningStatus status,
                                                  @RequestParam(required = false) LearningVisibility visibility,
                                                  @RequestParam(required = false) LearningOwnerType ownerType,
                                                  @RequestParam(required = false) Long organisationId,
                                                  @RequestParam(required = false) String q,
                                                  @RequestParam(required = false) Long cursor,
                                                  @RequestParam(required = false) Integer limit) {
        return review.list(kind, status, visibility, ownerType, organisationId, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/items/{id}")
    public LearningDtos.ItemView get(@PathVariable long id) {
        return review.get(id);
    }

    @PostMapping("/{id}/approve")
    public LearningDtos.ItemView approve(@PathVariable long id) {
        return review.approve(id);
    }

    @PostMapping("/{id}/reject")
    public LearningDtos.ItemView reject(@PathVariable long id, @Valid @RequestBody ReasonRequest request) {
        return review.reject(id, request.reason());
    }

    @PostMapping("/{id}/take-down")
    public LearningDtos.ItemView takeDown(@PathVariable long id, @Valid @RequestBody ReasonRequest request) {
        return review.takeDown(id, request.reason());
    }

    @PostMapping("/{id}/restore")
    public LearningDtos.ItemView restore(@PathVariable long id) {
        return review.restore(id);
    }

    @GetMapping("/settings")
    public LearningSettings.View settings() {
        return settings.view();
    }

    @PutMapping("/settings")
    public LearningSettings.View saveSettings(@RequestBody LearningSettings.View request) {
        return settings.update(request, lookup.context().userId());
    }
}
