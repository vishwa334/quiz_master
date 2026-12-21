package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CreateCreatorRequest;
import com.project.quizmasterbackend.dto.CreateCreatorResponse;
import com.project.quizmasterbackend.dto.SlugAvailabilityView;
import com.project.quizmasterbackend.dto.SlugSuggestionView;
import com.project.quizmasterbackend.services.CreatorService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Any signed-in person (a student, a teacher, a college admin) may become a creator; platform admins may not. */
@RestController
@RequestMapping("/api")
public class CreatorSignupController {

    private final CreatorService creators;

    public CreatorSignupController(CreatorService creators) {
        this.creators = creators;
    }

    @GetMapping("/creators/slug-suggestion")
    @PreAuthorize("isAuthenticated()")
    public SlugSuggestionView suggestion(@RequestParam(required = false) String name) {
        return creators.suggest(name);
    }

    @GetMapping("/creators/slug-available")
    @PreAuthorize("isAuthenticated()")
    public SlugAvailabilityView available(@RequestParam(required = false) String slug) {
        return creators.availability(slug);
    }

    @PostMapping("/me/creator")
    @PreAuthorize("isAuthenticated()")
    public CreateCreatorResponse become(@RequestBody CreateCreatorRequest request) {
        return creators.become(request);
    }
}
