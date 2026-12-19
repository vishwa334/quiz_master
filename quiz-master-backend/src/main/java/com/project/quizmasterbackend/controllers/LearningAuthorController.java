package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.learning.LearningAuthorService;
import com.project.quizmasterbackend.learning.LearningDtos;
import com.project.quizmasterbackend.learning.LearningKind;
import com.project.quizmasterbackend.learning.LearningStatus;
import com.project.quizmasterbackend.learning.LearningVisibility;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * The author studio API: tutorials, blogs and PDF notes of the caller's workspace (platform admin, creator, college admin or teacher;
 * students never). A teacher or creator reaches their own items, a college admin the whole college's; anything else is a 404.
 * Upload field name: "file".
 */
@RestController
@RequestMapping("/api/learning/items")
@PreAuthorize("hasAnyAuthority('ADMIN', 'ORG_COLLEGE_ADMIN', 'ORG_TEACHER', 'ORG_CREATOR')")
public class LearningAuthorController {

    private final LearningAuthorService service;

    public LearningAuthorController(LearningAuthorService service) {
        this.service = service;
    }

    @PostMapping
    public LearningDtos.ItemView create(@Valid @RequestBody LearningDtos.Request request) {
        return service.create(request);
    }

    @GetMapping
    public CursorPage<LearningDtos.ItemView> list(@RequestParam(required = false) LearningKind kind,
                                                  @RequestParam(required = false) LearningStatus status,
                                                  @RequestParam(required = false) LearningVisibility visibility,
                                                  @RequestParam(required = false) String q,
                                                  @RequestParam(required = false) Long cursor,
                                                  @RequestParam(required = false) Integer limit) {
        return service.list(kind, status, visibility, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/{id}")
    public LearningDtos.ItemView get(@PathVariable long id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public LearningDtos.ItemView update(@PathVariable long id, @Valid @RequestBody LearningDtos.Request request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(@PathVariable long id) {
        service.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/submit")
    public LearningDtos.ItemView submit(@PathVariable long id) {
        return service.submit(id);
    }

    @PostMapping("/{id}/publish")
    public LearningDtos.ItemView publish(@PathVariable long id) {
        return service.publish(id);
    }

    @PostMapping("/{id}/unpublish")
    public LearningDtos.ItemView unpublish(@PathVariable long id) {
        return service.unpublish(id);
    }

    @PostMapping("/{id}/archive")
    public LearningDtos.ItemView archive(@PathVariable long id) {
        return service.archive(id);
    }

    @PostMapping("/{id}/unarchive")
    public LearningDtos.ItemView unarchive(@PathVariable long id) {
        return service.unarchive(id);
    }

    /** Withdraw from review, reopen after a rejection, or turn an unpublished item into a draft. */
    @PostMapping("/{id}/draft")
    public LearningDtos.ItemView toDraft(@PathVariable long id) {
        return service.toDraft(id);
    }

    /** Withdraw the pending edit of a published item. */
    @PostMapping("/{id}/revision/discard")
    public LearningDtos.ItemView discardRevision(@PathVariable long id) {
        return service.discardRevision(id);
    }

    @PutMapping(value = "/{id}/file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public LearningDtos.ItemView uploadFile(@PathVariable long id, @RequestParam("file") MultipartFile file) {
        return service.uploadFile(id, file);
    }

    /** Phase 13: removes the cover image (for a published public creator item the removal waits for review like any edit). */
    @DeleteMapping("/{id}/cover")
    public LearningDtos.ItemView removeCover(@PathVariable long id) {
        return service.removeCover(id);
    }

    @PutMapping(value = "/{id}/cover", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public LearningDtos.ItemView setCover(@PathVariable long id, @RequestParam("file") MultipartFile file) {
        return service.setCover(id, file);
    }
}
