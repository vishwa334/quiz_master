package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.services.MediaService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * College staff (college admin and teacher): the college's own images, for question images and learning content. The same image rules
 * as every library (PNG, JPEG or WebP, 2 MB, type from the file's bytes); the college's total is kept under its quota (admin setting,
 * 500 MB by default; 409 MEDIA_QUOTA_EXCEEDED). Upload field name: "file".
 */
@RestController
@RequestMapping("/api/org/media")
@PreAuthorize("hasAnyAuthority('ORG_COLLEGE_ADMIN', 'ORG_TEACHER')")
public class OrgMediaController {

    private final MediaService media;

    public OrgMediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaView upload(@RequestParam("file") MultipartFile file) {
        return media.uploadForCollege(file);
    }

    @GetMapping
    public CursorPage<MediaView> list(@RequestParam(required = false) Long cursor, @RequestParam(required = false) Integer limit) {
        return media.listForOrganisation(cursor, CursorPaging.limit(limit));
    }
}
