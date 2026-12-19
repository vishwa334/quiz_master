package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.NotificationPreferenceRequest;
import com.project.quizmasterbackend.dto.NotificationPreferenceView;
import com.project.quizmasterbackend.services.NotificationPreferenceService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** The signed-in person's own notification switches (any role, own settings only). */
@RestController
@RequestMapping("/api/me/notification-preferences")
@PreAuthorize("isAuthenticated()")
public class NotificationPreferenceController {

    private final NotificationPreferenceService service;

    public NotificationPreferenceController(NotificationPreferenceService service) {
        this.service = service;
    }

    @GetMapping
    public List<NotificationPreferenceView> mine() {
        return service.mine();
    }

    @PutMapping
    public List<NotificationPreferenceView> update(@RequestBody List<@Valid NotificationPreferenceRequest> request) {
        return service.update(request);
    }
}
