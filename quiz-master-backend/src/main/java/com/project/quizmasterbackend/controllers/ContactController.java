package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.ContactMessageView;
import com.project.quizmasterbackend.dto.ContactRequest;
import com.project.quizmasterbackend.dto.ContactStatusRequest;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.models.ContactStatus;
import com.project.quizmasterbackend.services.ContactService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/** The public contact form (no login) and the platform admin's list of the messages it produced. */
@RestController
@RequestMapping("/api")
public class ContactController {

    private final ContactService service;

    public ContactController(ContactService service) {
        this.service = service;
    }

    /** Whether the public page should show the form. */
    @GetMapping("/public/contact/status")
    public ResponseEntity<Map<String, Boolean>> status() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("enabled", service.enabled()));
    }

    @PostMapping("/public/contact")
    public ResponseEntity<Map<String, String>> submit(@Valid @RequestBody ContactRequest request, HttpServletRequest http) {
        service.submit(request, http.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore()).body(Map.of("status", "RECEIVED"));
    }

    @GetMapping("/admin/contact-messages")
    @PreAuthorize("hasAuthority('ADMIN')")
    public CursorPage<ContactMessageView> list(@RequestParam(required = false) ContactStatus status,
                                               @RequestParam(required = false) Long cursor,
                                               @RequestParam(required = false) Integer limit) {
        return service.list(status, cursor, CursorPaging.limit(limit));
    }

    @PatchMapping("/admin/contact-messages/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    public ContactMessageView setStatus(@PathVariable long id, @Valid @RequestBody ContactStatusRequest request) {
        return service.setStatus(id, request.status());
    }
}
