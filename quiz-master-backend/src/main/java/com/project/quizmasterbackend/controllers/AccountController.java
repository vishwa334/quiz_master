package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.ChangePasswordRequest;
import com.project.quizmasterbackend.dto.CollegeApplicationRequest;
import com.project.quizmasterbackend.dto.CollegeApplicationResponse;
import com.project.quizmasterbackend.dto.JoinRequest;
import com.project.quizmasterbackend.dto.MeResponse;
import com.project.quizmasterbackend.dto.MembershipView;
import com.project.quizmasterbackend.dto.SwitchOrganisationRequest;
import com.project.quizmasterbackend.dto.SwitchOrganisationResponse;
import com.project.quizmasterbackend.services.AccountService;
import com.project.quizmasterbackend.services.OrganisationService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public application of a college, and the signed-in person's own account. */
@RestController
@RequestMapping("/api")
public class AccountController {

    private final AccountService accountService;
    private final OrganisationService organisationService;

    public AccountController(AccountService accountService, OrganisationService organisationService) {
        this.accountService = accountService;
        this.organisationService = organisationService;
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
        accountService.changePassword(request);
        return ResponseEntity.noContent().build();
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
