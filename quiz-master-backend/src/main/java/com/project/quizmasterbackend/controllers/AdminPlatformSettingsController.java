package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.PlatformSettingsView;
import com.project.quizmasterbackend.services.PlatformSettingsFacade;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Platform admin: every platform setting on one screen (a facade over the existing stores; the older per-area endpoints keep working). */
@RestController
@RequestMapping("/api/admin/platform-settings")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminPlatformSettingsController {

    private final PlatformSettingsFacade settings;
    private final TenantLookup lookup;

    public AdminPlatformSettingsController(PlatformSettingsFacade settings, TenantLookup lookup) {
        this.settings = settings;
        this.lookup = lookup;
    }

    @GetMapping
    public PlatformSettingsView get() {
        return settings.view();
    }

    @PutMapping
    public PlatformSettingsView put(@RequestBody PlatformSettingsView request) {
        return settings.update(request, lookup.context().userId());
    }
}
