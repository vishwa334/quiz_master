package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.services.MediaService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Platform admin: the media library (images used by the public pages). Upload field name: "file". */
@RestController
@RequestMapping("/api/admin/media")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminMediaController {

    private final MediaService media;

    public AdminMediaController(MediaService media) {
        this.media = media;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public MediaView upload(@RequestParam("file") MultipartFile file) {
        return media.upload(file);
    }

    @GetMapping
    public CursorPage<MediaView> list(@RequestParam(required = false) Long cursor,
                                      @RequestParam(required = false) Integer limit) {
        return media.list(cursor, CursorPaging.limit(limit));
    }
}
