package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;

/**
 * The only way /api/org/** services learn the organisation: from the TenantContext, never from a request parameter.
 * An id that belongs to another organisation is reported as 404, exactly like an id that does not exist.
 */
@Component
public class TenantLookup {

    private final DepartmentRepository departments;
    private final MembershipRepository memberships;

    public TenantLookup(DepartmentRepository departments, MembershipRepository memberships) {
        this.departments = departments;
        this.memberships = memberships;
    }

    public TenantContext context() {
        TenantContext ctx = TenantHolder.get();
        if (ctx == null) throw new AccessDeniedException("Not authenticated");
        return ctx;
    }

    /** 403 when the token has no active organisation. */
    public TenantContext requireOrganisation() {
        TenantContext ctx = context();
        if (ctx.organisationId() == null) throw new AccessDeniedException("No active organisation");
        return ctx;
    }

    public long organisationId() {
        return requireOrganisation().organisationId();
    }

    public Department department(long id) {
        return departments.findByIdAndOrganisationId(id, organisationId())
                .orElseThrow(() -> new NotFoundException("Department", id));
    }

    /** With user, organisation and departments loaded. */
    public Membership membership(long id) {
        return memberships.findDetailed(id, organisationId())
                .orElseThrow(() -> new NotFoundException("Membership", id));
    }
}
