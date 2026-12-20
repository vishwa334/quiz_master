package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.ChangeEmailRequest;
import com.project.quizmasterbackend.dto.ChangePasswordRequest;
import com.project.quizmasterbackend.dto.CollegeApplicationRequest;
import com.project.quizmasterbackend.dto.CollegeApplicationResponse;
import com.project.quizmasterbackend.dto.JoinRequest;
import com.project.quizmasterbackend.dto.MeResponse;
import com.project.quizmasterbackend.dto.MembershipView;
import com.project.quizmasterbackend.dto.SwitchOrganisationRequest;
import com.project.quizmasterbackend.dto.SwitchOrganisationResponse;
import com.project.quizmasterbackend.services.AccountService;
import com.project.quizmasterbackend.services.EmailChangeService;
import com.project.quizmasterbackend.services.OrganisationService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/** Public application of a college, and the signed-in person's own account. */
@RestController
@RequestMapping("/api")
public class AccountController {

    private final AccountService accountService;
    private final OrganisationService organisationService;
    private final EmailChangeService emailChange;

    public AccountController(AccountService accountService, OrganisationService organisationService, EmailChangeService emailChange) {
        this.accountService = accountService;
        this.organisationService = organisationService;
        this.emailChange = emailChange;
    }

    /** Public: a college applies; the platform admin approves or rejects. */
    @PostMapping("/public/college-applications")
    public CollegeApplicationResponse applyCollege(@Valid @RequestBody CollegeApplicationRequest request) {
        return organisationService.apply(request);
    }

    @GetMapping("/me")
    @PreAuthorize("isAuthenticated()")
    public MeResponse me() {
        return accountService.me();
    }

    @PostMapping("/me/password")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        // The old token stops working with the old password; the new one comes back in a header so the answer stays 204.
        String token = accountService.changePassword(request);
        return ResponseEntity.noContent().header("X-Auth-Token", token).build();
    }

    /** Phase 13: change my own email address. The new address switches only after its link is used; the old address gets a notice. */
    @PostMapping("/me/email")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, String>> changeEmail(@Valid @RequestBody ChangeEmailRequest request, HttpServletRequest http) {
        String pending = emailChange.request(request.newEmail(), request.currentPassword(), http.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore()).body(Map.of("status", "PENDING", "pendingEmail", pending));
    }

    @PostMapping("/me/memberships")
    @PreAuthorize("hasAuthority('USER')")
    public MembershipView requestToJoin(@Valid @RequestBody JoinRequest request) {
        return accountService.requestToJoin(request);
    }

    @PostMapping("/auth/switch-organisation")
    @PreAuthorize("isAuthenticated()")
    public SwitchOrganisationResponse switchOrganisation(@RequestBody SwitchOrganisationRequest request) {
        return accountService.switchOrganisation(request);
    }
}
