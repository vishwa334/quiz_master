package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.DepartmentView;
import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.JoinCodeGenerator;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Departments of the caller's organisation; the organisation always comes from the TenantContext. */
@Service
public class DepartmentService {

    private final DepartmentRepository departments;
    private final AuditService audit;
    private final TenantLookup lookup;

    public DepartmentService(DepartmentRepository departments, AuditService audit, TenantLookup lookup) {
        this.departments = departments;
        this.audit = audit;
        this.lookup = lookup;
    }

    /** College admin: all departments with join codes. Teacher and student: their own departments, no join code. */
    @Transactional(readOnly = true)
    public CursorPage<DepartmentView> list(Long cursor, int limit) {
        TenantContext ctx = lookup.requireOrganisation();
        boolean admin = ctx.has(MembershipRole.COLLEGE_ADMIN);
        Set<Long> own = ctx.ownDepartmentIds();
        if (!admin && own.isEmpty()) return new CursorPage<>(List.of(), null);
        Specification<Department> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), ctx.organisationId()));
            if (!admin) p.add(root.get("id").in(own));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Department> rows = CursorPaging.fetch(departments, spec, cursor, limit);
        return CursorPaging.page(rows, limit, Department::getId, page -> page.stream().map(d -> DepartmentView.from(d, admin)).toList());
    }

    @Transactional
    public DepartmentView create(String name) {
        TenantContext ctx = lookup.requireOrganisation();
        String clean = name.trim();
        if (departments.existsByOrganisationIdAndNameIgnoreCase(ctx.organisationId(), clean)) {
            throw new ConflictException("A department with this name already exists");
        }
        Department d = new Department();
        d.setOrganisationId(ctx.organisationId());
        d.setName(clean);
        d.setJoinCode(JoinCodeGenerator.unique(departments::existsByJoinCode));
        departments.save(d);
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.DEPT_CREATED, "DEPARTMENT", d.getId(), "name=" + clean);
        return DepartmentView.from(d, true);
    }

    @Transactional
    public DepartmentView rename(long id, String name) {
        TenantContext ctx = lookup.requireOrganisation();
        Department d = lookup.department(id);
        String clean = name.trim();
        if (departments.existsByOrganisationIdAndNameIgnoreCaseAndIdNot(ctx.organisationId(), clean, id)) {
            throw new ConflictException("A department with this name already exists");
        }
        d.setName(clean);
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.DEPT_UPDATED, "DEPARTMENT", d.getId(), "name=" + clean);
        return DepartmentView.from(d, true);
    }

    @Transactional
    public DepartmentView archive(long id) {
        TenantContext ctx = lookup.requireOrganisation();
        Department d = lookup.department(id);
        d.getStatus().requireMoveTo(DepartmentStatus.ARCHIVED);
        d.setStatus(DepartmentStatus.ARCHIVED);
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.DEPT_ARCHIVED, "DEPARTMENT", d.getId(), null);
        return DepartmentView.from(d, true);
    }

    /** The old code stops working at once. The new code is never written to the audit log. */
    @Transactional
    public DepartmentView regenerateCode(long id) {
        TenantContext ctx = lookup.requireOrganisation();
        Department d = lookup.department(id);
        if (d.getStatus() == DepartmentStatus.ARCHIVED) {
            throw new ConflictException("An archived department has no join code");
        }
        d.setJoinCode(JoinCodeGenerator.unique(departments::existsByJoinCode));
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.DEPT_CODE_REGENERATED, "DEPARTMENT", d.getId(), null);
        return DepartmentView.from(d, true);
    }
}
