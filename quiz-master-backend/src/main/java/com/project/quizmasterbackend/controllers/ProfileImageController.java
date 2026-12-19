package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.ProfileImageView;
import com.project.quizmasterbackend.services.ProfileImageService;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/** Profile photo (any signed-in person, their own) and college logo (the college admin, their own college). Upload field name: "file". */
@RestController
public class ProfileImageController {

    private final ProfileImageService images;

    public ProfileImageController(ProfileImageService images) {
        this.images = images;
    }

    @PutMapping(value = "/api/me/photo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("isAuthenticated()")
    public ProfileImageView setPhoto(@RequestParam("file") MultipartFile file) {
        return images.setPhoto(file);
    }

    @DeleteMapping("/api/me/photo")
    @PreAuthorize("isAuthenticated()")
    public ProfileImageView removePhoto() {
        return images.removePhoto();
    }

    @PutMapping(value = "/api/org/logo", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('ORG_COLLEGE_ADMIN')")
    public ProfileImageView setLogo(@RequestParam("file") MultipartFile file) {
        return images.setLogo(file);
    }

    @DeleteMapping("/api/org/logo")
    @PreAuthorize("hasAuthority('ORG_COLLEGE_ADMIN')")
    public ProfileImageView removeLogo() {
        return images.removeLogo();
    }
}
