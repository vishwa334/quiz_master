package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CreatorProfileRequest;
import com.project.quizmasterbackend.dto.CreatorProfileView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.dto.SlugChangeRequest;
import com.project.quizmasterbackend.services.CreatorService;
import com.project.quizmasterbackend.services.MediaService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/**
 * The creator's own workspace (token organisation, role CREATOR). A suspended creator holds no CREATOR authority,
 * so every call here is 403. Upload field name: "file".
 */
@RestController
@RequestMapping("/api/creator")
@PreAuthorize("hasAuthority('ORG_CREATOR')")
public class CreatorController {

    private final CreatorService creators;
    private final MediaService media;

    public CreatorController(CreatorService creators, MediaService media) {
        this.creators = creators;
        this.media = media;
    }

    @GetMapping("/profile")
    public CreatorProfileView profile() {
        return creators.profile();
    }

    @PutMapping("/profile")
    public CreatorProfileView updateProfile(@RequestBody CreatorProfileRequest request) {
        return creators.updateProfile(request);
    }

    @PutMapping("/slug")
    public CreatorProfileView changeSlug(@RequestBody SlugChangeRequest request) {
        return creators.changeSlug(request.slug());
    }

    @PostMapping(value = "/media", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaView upload(@RequestParam("file") MultipartFile file) {
        return media.uploadForOrganisation(file);
    }

    @GetMapping("/media")
    public CursorPage<MediaView> listMedia(@RequestParam(required = false) Long cursor,
                                           @RequestParam(required = false) Integer limit) {
        return media.listForOrganisation(cursor, CursorPaging.limit(limit));
    }
}
