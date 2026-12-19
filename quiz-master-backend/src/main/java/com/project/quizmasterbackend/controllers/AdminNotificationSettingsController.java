package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.NotificationSettingsView;
import com.project.quizmasterbackend.services.PlatformSettings;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Platform admin: the email verification requirement, the exam reminder times and the contact form switch. */
@RestController
@RequestMapping("/api/admin/notification-settings")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminNotificationSettingsController {

    private final PlatformSettings settings;
    private final TenantLookup lookup;

    public AdminNotificationSettingsController(PlatformSettings settings, TenantLookup lookup) {
        this.settings = settings;
        this.lookup = lookup;
    }

    @GetMapping
    public NotificationSettingsView get() {
        return settings.view();
    }

    @PutMapping
    public NotificationSettingsView put(@RequestBody NotificationSettingsView request) {
        return settings.update(request, lookup.context().userId());
    }
}
