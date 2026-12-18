package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.DevMailboxDetailView;
import com.project.quizmasterbackend.dto.DevMailboxView;
import com.project.quizmasterbackend.dto.EmailConfigView;
import com.project.quizmasterbackend.dto.EmailDetailView;
import com.project.quizmasterbackend.dto.EmailView;
import com.project.quizmasterbackend.dto.TestEmailRequest;
import com.project.quizmasterbackend.email.EmailAdminService;
import com.project.quizmasterbackend.email.EmailStatus;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Platform admin: email log, retry/cancel, test email, read-only config and the dev mailbox. Cursor lists, newest first. */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminEmailController {

    private final EmailAdminService service;

    public AdminEmailController(EmailAdminService service) {
        this.service = service;
    }

    @GetMapping("/emails")
    public CursorPage<EmailView> list(@RequestParam(required = false) EmailStatus status,
                                      @RequestParam(required = false) String provider,
                                      @RequestParam(required = false) String q,
                                      @RequestParam(required = false) Long cursor,
                                      @RequestParam(required = false) Integer limit) {
        return service.list(status, provider, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/emails/config")
    public EmailConfigView config() {
        return service.config();
    }

    @GetMapping("/emails/{id}")
    public EmailDetailView detail(@PathVariable long id) {
        return service.detail(id);
    }

    @PostMapping("/emails/{id}/retry")
    public EmailView retry(@PathVariable long id) {
        return service.retry(id);
    }

    @PostMapping("/emails/{id}/cancel")
    public EmailView cancel(@PathVariable long id) {
        return service.cancel(id);
    }

    @PostMapping("/emails/test")
    @ResponseStatus(HttpStatus.OK)
    public EmailView test(@Valid @RequestBody TestEmailRequest request) {
        return service.queueTest(request.to());
    }

    @GetMapping("/dev-mailbox")
    public CursorPage<DevMailboxView> devMailbox(@RequestParam(required = false) Long cursor,
                                                 @RequestParam(required = false) Integer limit) {
        return service.devMailbox(cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/dev-mailbox/{id}")
    public DevMailboxDetailView devMailboxMessage(@PathVariable long id) {
        return service.devMailboxMessage(id);
    }
}
