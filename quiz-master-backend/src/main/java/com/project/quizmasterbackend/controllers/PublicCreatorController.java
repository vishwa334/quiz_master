package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.services.CreatorService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/** A creator's public page data. No login; only fields meant to be public. */
@RestController
@RequestMapping("/api/public/creators")
public class PublicCreatorController {

    private final CreatorService creators;

    public PublicCreatorController(CreatorService creators) {
        this.creators = creators;
    }

    @GetMapping("/{slug}")
    public ResponseEntity<Object> page(@PathVariable String slug) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(30)).cachePublic())
                .body(creators.publicPage(slug));
    }
}
