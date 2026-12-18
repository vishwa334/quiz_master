package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CreatorAdminView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.ReasonRequest;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.services.CreatorAdminService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Platform admin: creators (individual workspaces). Cursor-based, newest first. */
@RestController
@RequestMapping("/api/admin/creators")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminCreatorController {

    private final CreatorAdminService creators;

    public AdminCreatorController(CreatorAdminService creators) {
        this.creators = creators;
    }

    @GetMapping
    public CursorPage<CreatorAdminView> list(@RequestParam(required = false) OrganisationStatus status,
                                             @RequestParam(required = false) String q,
                                             @RequestParam(required = false) Long cursor,
                                             @RequestParam(required = false) Integer limit) {
        return creators.list(status, q, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/{id}/suspend")
    public CreatorAdminView suspend(@PathVariable long id, @Valid @RequestBody(required = false) ReasonRequest body) {
        return creators.suspend(id, body == null ? null : body.reason());
    }

    @PostMapping("/{id}/reactivate")
    public CreatorAdminView reactivate(@PathVariable long id) {
        return creators.reactivate(id);
    }
}
