package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.EmailTemplateHistoryView;
import com.project.quizmasterbackend.dto.EmailTemplateItemView;
import com.project.quizmasterbackend.dto.EmailTemplatePreviewView;
import com.project.quizmasterbackend.dto.EmailTemplateRequest;
import com.project.quizmasterbackend.dto.EmailTemplateView;
import com.project.quizmasterbackend.email.EmailTemplateAdminService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Platform admin: the editable email templates (list, edit, preview, history, reset to the built-in text). */
@RestController
@RequestMapping("/api/admin/email-templates")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminEmailTemplateController {

    private final EmailTemplateAdminService service;

    public AdminEmailTemplateController(EmailTemplateAdminService service) {
        this.service = service;
    }

    @GetMapping
    public List<EmailTemplateItemView> list() {
        return service.list();
    }

    @GetMapping("/{key}")
    public EmailTemplateView get(@PathVariable String key) {
        return service.get(key);
    }

    @PutMapping("/{key}")
    public EmailTemplateView save(@PathVariable String key, @RequestBody EmailTemplateRequest request) {
        return service.save(key, request);
    }

    /** Reset to the built-in text. */
    @DeleteMapping("/{key}")
    public EmailTemplateView reset(@PathVariable String key) {
        return service.reset(key);
    }

    @PostMapping("/{key}/preview")
    public EmailTemplatePreviewView preview(@PathVariable String key, @RequestBody(required = false) EmailTemplateRequest request) {
        return service.preview(key, request);
    }

    @GetMapping("/{key}/history")
    public CursorPage<EmailTemplateHistoryView> history(@PathVariable String key, @RequestParam(required = false) Long cursor,
                                                         @RequestParam(required = false) Integer limit) {
        return service.history(key, cursor, CursorPaging.limit(limit));
    }
}
