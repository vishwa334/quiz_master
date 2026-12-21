package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.AuditView;
import com.project.quizmasterbackend.dto.MemberDetailView;
import com.project.quizmasterbackend.dto.RemoveMemberRequest;
import com.project.quizmasterbackend.dto.UpdateMemberRequest;
import com.project.quizmasterbackend.dto.CreateMemberRequest;
import com.project.quizmasterbackend.dto.CreateMemberResponse;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.DepartmentIdsRequest;
import com.project.quizmasterbackend.dto.DepartmentRequest;
import com.project.quizmasterbackend.dto.DepartmentView;
import com.project.quizmasterbackend.dto.MemberView;
import com.project.quizmasterbackend.dto.OrgProfileRequest;
import com.project.quizmasterbackend.dto.OrganisationView;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.DepartmentService;
import com.project.quizmasterbackend.services.MembershipService;
import com.project.quizmasterbackend.services.OrganisationService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * The caller's own college. The organisation comes from the token (TenantContext), never from the URL;
 * an id from another college is a 404. Lists are cursor-based (newest first).
 */
@RestController
@RequestMapping("/api/org")
public class OrgController {

    private static final String ANY_ORG = "hasAnyAuthority('ORG_COLLEGE_ADMIN','ORG_TEACHER','ORG_STUDENT')";
    private static final String COLLEGE_ADMIN = "hasAuthority('ORG_COLLEGE_ADMIN')";
    private static final String ADMIN_OR_TEACHER = "hasAnyAuthority('ORG_COLLEGE_ADMIN','ORG_TEACHER')";

    private final OrganisationService organisations;
    private final DepartmentService departments;
    private final MembershipService members;
    private final AuditService audit;
    private final TenantLookup lookup;

    public OrgController(OrganisationService organisations, DepartmentService departments, MembershipService members,
                         AuditService audit, TenantLookup lookup) {
        this.organisations = organisations;
        this.departments = departments;
        this.members = members;
        this.audit = audit;
        this.lookup = lookup;
    }

    // ---- profile

    @GetMapping("/profile")
    @PreAuthorize(ANY_ORG)
    public OrganisationView profile() {
        return organisations.profile();
    }

    @PutMapping("/profile")
    @PreAuthorize(COLLEGE_ADMIN)
    public OrganisationView updateProfile(@Valid @RequestBody OrgProfileRequest request) {
        return organisations.updateProfile(request);
    }

    // ---- departments

    @GetMapping("/departments")
    @PreAuthorize(ANY_ORG)
    public CursorPage<DepartmentView> listDepartments(@RequestParam(required = false) Long cursor,
                                                      @RequestParam(required = false) Integer limit) {
        return departments.list(cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/departments")
    @PreAuthorize(COLLEGE_ADMIN)
    public DepartmentView createDepartment(@Valid @RequestBody DepartmentRequest request) {
        return departments.create(request.name());
    }

    @PutMapping("/departments/{id}")
    @PreAuthorize(COLLEGE_ADMIN)
    public DepartmentView renameDepartment(@PathVariable long id, @Valid @RequestBody DepartmentRequest request) {
        return departments.rename(id, request.name());
    }

    @PostMapping("/departments/{id}/archive")
    @PreAuthorize(COLLEGE_ADMIN)
    public DepartmentView archiveDepartment(@PathVariable long id) {
        return departments.archive(id);
    }

    @PostMapping("/departments/{id}/regenerate-code")
    @PreAuthorize(COLLEGE_ADMIN)
    public DepartmentView regenerateCode(@PathVariable long id) {
        return departments.regenerateCode(id);
    }

    // ---- members

    @GetMapping("/members")
    @PreAuthorize(ADMIN_OR_TEACHER)
    public CursorPage<MemberView> listMembers(@RequestParam(required = false) MembershipRole role,
                                              @RequestParam(required = false) MembershipStatus status,
                                              @RequestParam(required = false) Long departmentId,
                                              @RequestParam(required = false) String q,
                                              @RequestParam(required = false) Long cursor,
                                              @RequestParam(required = false) Integer limit) {
        return members.list(role, status, departmentId, q, cursor, CursorPaging.limit(limit));
    }

    @PostMapping("/members")
    @PreAuthorize(COLLEGE_ADMIN)
    public CreateMemberResponse createMember(@Valid @RequestBody CreateMemberRequest request) {
        return members.create(request);
    }

    @PostMapping("/members/{membershipId}/approve")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberView approve(@PathVariable long membershipId) {
        return members.approve(membershipId);
    }

    @PostMapping("/members/{membershipId}/reject")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberView reject(@PathVariable long membershipId) {
        return members.reject(membershipId);
    }

    @PostMapping("/members/{membershipId}/suspend")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberView suspend(@PathVariable long membershipId) {
        return members.suspend(membershipId);
    }

    @PostMapping("/members/{membershipId}/reactivate")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberView reactivate(@PathVariable long membershipId) {
        return members.reactivate(membershipId);
    }

    @PostMapping("/members/{membershipId}/remove")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberView remove(@PathVariable long membershipId, @Valid @RequestBody(required = false) RemoveMemberRequest request) {
        return members.remove(membershipId, request == null ? null : request.reason());
    }

    @GetMapping("/members/{membershipId}")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberDetailView memberDetail(@PathVariable long membershipId) {
        return members.detail(membershipId);
    }

    @PutMapping("/members/{membershipId}")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberDetailView updateMember(@PathVariable long membershipId, @Valid @RequestBody UpdateMemberRequest request) {
        return members.update(membershipId, request);
    }

    @PutMapping("/members/{membershipId}/departments")
    @PreAuthorize(COLLEGE_ADMIN)
    public MemberView changeDepartments(@PathVariable long membershipId, @Valid @RequestBody DepartmentIdsRequest request) {
        return members.changeDepartments(membershipId, request.departmentIds());
    }

    // ---- audit

    @GetMapping("/audit-log")
    @PreAuthorize(COLLEGE_ADMIN)
    public CursorPage<AuditView> auditLog(@RequestParam(required = false) Long cursor,
                                          @RequestParam(required = false) Integer limit) {
        return audit.page(lookup.organisationId(), null, cursor, CursorPaging.limit(limit));
    }
}
