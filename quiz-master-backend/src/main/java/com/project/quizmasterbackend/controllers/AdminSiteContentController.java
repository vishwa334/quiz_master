package com.project.quizmasterbackend.controllers;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.SiteHistoryView;
import com.project.quizmasterbackend.dto.SitePageView;
import com.project.quizmasterbackend.dto.SiteSectionView;
import com.project.quizmasterbackend.services.SiteContentService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Platform admin: edit the public pages. PUT takes the section's content object itself as the body
 * (for example {"visible":true,"headline":"..."}); it only changes the draft until /publish.
 */
@RestController
@RequestMapping("/api/admin/site-content")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminSiteContentController {

    private final SiteContentService service;

    public AdminSiteContentController(SiteContentService service) {
        this.service = service;
    }

    @GetMapping("/{page}")
    public SitePageView page(@PathVariable String page) {
        return service.adminPage(page);
    }

    @PutMapping("/{page}/{section}")
    public SiteSectionView saveDraft(@PathVariable String page, @PathVariable String section, @RequestBody JsonNode content) {
        return service.saveDraft(page, section, content);
    }

    @PostMapping("/{page}/{section}/publish")
    public SiteSectionView publish(@PathVariable String page, @PathVariable String section) {
        return service.publish(page, section);
    }

    @GetMapping("/{page}/{section}/history")
    public CursorPage<SiteHistoryView> history(@PathVariable String page, @PathVariable String section,
                                               @RequestParam(required = false) Long cursor,
                                               @RequestParam(required = false) Integer limit) {
        return service.history(page, section, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/{page}/{section}/restore/{version}")
    public SiteSectionView restore(@PathVariable String page, @PathVariable String section, @PathVariable int version) {
        return service.restore(page, section, version);
    }
}
