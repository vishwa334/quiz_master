package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.OrgEmailView;
import com.project.quizmasterbackend.email.EmailAdminService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** College admin: emails of the caller's own college (recipient and status only). Organisation comes from the token. */
@RestController
@RequestMapping("/api/org/emails")
public class OrgEmailController {

    private final EmailAdminService service;

    public OrgEmailController(EmailAdminService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ORG_COLLEGE_ADMIN')")
    public CursorPage<OrgEmailView> list(@RequestParam(required = false) Long cursor,
                                         @RequestParam(required = false) Integer limit) {
        return service.listForOrganisation(cursor, CursorPaging.limit(limit));
    }
}
