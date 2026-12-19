package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.AdminUserView;
import com.project.quizmasterbackend.dto.AuditView;
import com.project.quizmasterbackend.dto.CreateOrganisationRequest;
import com.project.quizmasterbackend.dto.CreateOrganisationResponse;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.OrganisationView;
import com.project.quizmasterbackend.dto.PlatformRolesRequest;
import com.project.quizmasterbackend.dto.ReasonRequest;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.services.AdminUserService;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.OrganisationService;
import com.project.quizmasterbackend.support.CursorPaging;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Platform admin: colleges, accounts and the platform audit log. Lists are cursor-based (newest first). */
@RestController
@RequestMapping("/api/admin")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminController {

    private final OrganisationService organisations;
    private final AdminUserService users;
    private final AuditService audit;

    public AdminController(OrganisationService organisations, AdminUserService users, AuditService audit) {
        this.organisations = organisations;
        this.users = users;
        this.audit = audit;
    }

    @PostMapping("/organisations")
    public CreateOrganisationResponse createOrganisation(@Valid @RequestBody CreateOrganisationRequest request) {
        return organisations.create(request);
    }

    @GetMapping("/organisations")
    public CursorPage<OrganisationView> listOrganisations(@RequestParam(required = false) OrganisationStatus status,
                                                          @RequestParam(required = false) String q,
                                                          @RequestParam(required = false) Long cursor,
                                                          @RequestParam(required = false) Integer limit) {
        return organisations.list(status, q, cursor, CursorPaging.limit(limit));
    }

    @GetMapping("/organisations/{id}")
    public OrganisationView getOrganisation(@PathVariable long id) {
        return organisations.detail(id);
    }

    @PostMapping("/organisations/{id}/approve")
    public OrganisationView approve(@PathVariable long id) {
        return organisations.approve(id);
    }

    @PostMapping("/organisations/{id}/reject")
    public OrganisationView reject(@PathVariable long id, @Valid @RequestBody(required = false) ReasonRequest body) {
        return organisations.reject(id, body == null ? null : body.reason());
    }

    @PostMapping("/organisations/{id}/suspend")
    public OrganisationView suspend(@PathVariable long id, @Valid @RequestBody(required = false) ReasonRequest body) {
        return organisations.suspend(id, body == null ? null : body.reason());
    }

    @PostMapping("/organisations/{id}/reactivate")
    public OrganisationView reactivate(@PathVariable long id) {
        return organisations.reactivate(id);
    }

    @GetMapping("/users")
    public CursorPage<AdminUserView> listUsers(@RequestParam(required = false) String q,
                                               @RequestParam(required = false) String status,
                                               @RequestParam(required = false) Long cursor,
                                               @RequestParam(required = false) Integer limit) {
        return users.list(q, status, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/users/{id}/suspend")
    public AdminUserView suspendUser(@PathVariable long id) {
        return users.suspend(id);
    }

    @PostMapping("/users/{id}/reactivate")
    public AdminUserView reactivateUser(@PathVariable long id) {
        return users.reactivate(id);
    }

    /** Platform roles (USER, ADMIN) of an account. Needs a reason; an admin cannot remove their own ADMIN role nor the last active one. */
    @PutMapping("/users/{id}/platform-roles")
    public AdminUserView changePlatformRoles(@PathVariable long id, @Valid @RequestBody PlatformRolesRequest request) {
        return users.changePlatformRoles(id, request.roles(), request.reason());
    }

    @GetMapping("/audit-log")
    public CursorPage<AuditView> auditLog(@RequestParam(required = false) Long organisationId,
                                          @RequestParam(required = false) String action,
                                          @RequestParam(required = false) Long cursor,
                                          @RequestParam(required = false) Integer limit) {
        return audit.page(organisationId, action, cursor, CursorPaging.limit(limit));
    }
}
