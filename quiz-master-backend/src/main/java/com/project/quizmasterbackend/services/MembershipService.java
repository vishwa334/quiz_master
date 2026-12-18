package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CreateMemberRequest;
import com.project.quizmasterbackend.dto.CreateMemberResponse;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.DepartmentRef;
import com.project.quizmasterbackend.dto.MemberView;
import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.BulkMemberAction;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Memberships: joining with a code, creation and state changes by the college admin, department assignment and the
 * member list. Every /api/org method takes the organisation from the TenantContext only.
 */
@Service
public class MembershipService {

    /** A validated request to join a department; build it before creating the account so errors leave no trace. */
    public record JoinPlan(Department department, MembershipRole role, String registrationNo) {
    }

    private final MembershipRepository memberships;
    private final DepartmentRepository departments;
    private final OrganisationRepository organisations;
    private final UserProvisioningService provisioning;
    private final AuditService audit;
    private final TenantLookup lookup;

    public MembershipService(MembershipRepository memberships, DepartmentRepository departments,
                             OrganisationRepository organisations, UserProvisioningService provisioning,
                             AuditService audit, TenantLookup lookup) {
        this.memberships = memberships;
        this.departments = departments;
        this.organisations = organisations;
        this.provisioning = provisioning;
        this.audit = audit;
        this.lookup = lookup;
    }

    // ---------------------------------------------------------------- joining with a join code

    /** Validates a join request. Unknown or archived codes are a 400 field error on joinCode. */
    @Transactional(readOnly = true)
    public JoinPlan planJoin(String joinCode, MembershipRole joinAs, String registrationNo) {
        if (joinAs != MembershipRole.STUDENT && joinAs != MembershipRole.TEACHER) {
            throw new FieldValidationException("joinAs", "must be STUDENT or TEACHER");
        }
        Department dept = departments.findByJoinCodeAndStatus(joinCode.trim().toUpperCase(Locale.ROOT), DepartmentStatus.ACTIVE)
                .orElseThrow(() -> new FieldValidationException("joinCode", "unknown or archived join code"));
        String regNo = null;
        if (joinAs == MembershipRole.STUDENT) {
            if (!SpecSupport.hasText(registrationNo)) {
                throw new FieldValidationException("registrationNo", "is required for students");
            }
            regNo = registrationNo.trim();
            requireFreeRegistrationNo(dept.getOrganisationId(), regNo);
        }
        return new JoinPlan(dept, joinAs, regNo);
    }

    /** Creates the PENDING membership for a validated plan (the college admin approves it later). */
    @Transactional
    public Membership requestToJoin(User user, JoinPlan plan) {
        long orgId = plan.department().getOrganisationId();
        if (memberships.existsByUser_UserIdAndOrganisation_IdAndRole(user.getUserId(), orgId, plan.role())) {
            throw new ConflictException("You already have, or have requested, this role in this college");
        }
        Organisation org = organisations.getReferenceById(orgId);
        Membership m = newMembership(user, org, plan.role(), MembershipStatus.PENDING, plan.registrationNo(), Set.of(plan.department()));
        memberships.save(m);
        audit.record(user.getUserId(), orgId, AuditAction.MEMBER_REQUESTED, "MEMBERSHIP", m.getId(), "role=" + plan.role());
        return m;
    }

    // ---------------------------------------------------------------- college admin: create and change

    @Transactional
    public CreateMemberResponse create(CreateMemberRequest req) {
        TenantContext ctx = lookup.requireOrganisation();
        long orgId = ctx.organisationId();
        MembershipRole role = req.role();
        if (role == MembershipRole.CREATOR) {
            throw new FieldValidationException("role", "must be COLLEGE_ADMIN, TEACHER or STUDENT");
        }
        List<Long> ids = distinct(req.departmentIds());
        role.requireDepartmentCount(ids.size());
        String regNo = null;
        if (role == MembershipRole.STUDENT) {
            if (!SpecSupport.hasText(req.registrationNo())) {
                throw new FieldValidationException("registrationNo", "is required for students");
            }
            regNo = req.registrationNo().trim();
        }
        Set<Department> depts = resolveDepartments(ids, orgId);
        if (regNo != null) requireFreeRegistrationNo(orgId, regNo);

        User user = provisioning.findByEmail(req.email());
        String temporaryPassword = null;
        if (user != null) {
            requireNotPlatformAdmin(user);
            if (memberships.existsByUser_UserIdAndOrganisation_IdAndRole(user.getUserId(), orgId, role)) {
                throw new ConflictException("This person already has this role in the college");
            }
        } else {
            if (!SpecSupport.hasText(req.username())) {
                throw new FieldValidationException("username", "is required for a new account");
            }
            UserProvisioningService.Created created = provisioning.createWithTemporaryPassword(
                    req.firstName(), req.lastName(), req.email(), req.username());
            user = created.user();
            temporaryPassword = created.temporaryPassword();
        }
        Membership m = createActiveMembership(user, orgId, role, regNo, depts);
        audit.record(ctx.userId(), orgId, AuditAction.MEMBER_CREATED, "MEMBERSHIP", m.getId(), "role=" + role);
        return new CreateMemberResponse(MemberView.from(m, refs(m.getDepartments())), temporaryPassword);
    }

    @Transactional
    public MemberView approve(long id) {
        return move(id, MembershipStatus.ACTIVE, AuditAction.MEMBER_APPROVED);
    }

    @Transactional
    public MemberView reject(long id) {
        return move(id, MembershipStatus.REJECTED, AuditAction.MEMBER_REJECTED);
    }

    @Transactional
    public MemberView suspend(long id) {
        return move(id, MembershipStatus.SUSPENDED, AuditAction.MEMBER_SUSPENDED);
    }

    @Transactional
    public MemberView reactivate(long id) {
        return move(id, MembershipStatus.ACTIVE, AuditAction.MEMBER_REACTIVATED);
    }

    private MemberView move(long id, MembershipStatus next, AuditAction action) {
        TenantContext ctx = lookup.requireOrganisation();
        Membership m = lookup.membership(id);
        long admins = memberships.countByOrganisation_IdAndRoleAndStatus(ctx.organisationId(), MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE);
        applyMove(m, next, action, ctx, admins, "");
        return MemberView.from(m, refs(m.getDepartments()));
    }

    /** State machine, guard rails, the change and its audit row; the one place every single and bulk change goes through. */
    private void applyMove(Membership m, MembershipStatus next, AuditAction action, TenantContext ctx, long activeAdmins,
                           String auditExtra) {
        m.getStatus().requireMoveTo(next);
        MembershipRules.requireAllowed(m, next, ctx.userId(), activeAdmins);
        m.setStatus(next);
        m.setDecidedAt(Instant.now());
        m.setDecidedBy(ctx.userId());
        audit.record(ctx.userId(), ctx.organisationId(), action, "MEMBERSHIP", m.getId(), "role=" + m.getRole() + auditExtra);
    }

    // ---------------------------------------------------------------- bulk actions

    public static final int MAX_BULK = 200;

    /** Result of one membership in a bulk action. errorCode: NOT_FOUND, INVALID_TRANSITION, LAST_ADMIN or SELF_ACTION. */
    public record BulkItemResult(long membershipId, boolean ok, String errorCode, String message) {
    }

    /**
     * Applies one action to up to 200 memberships of the caller's college. Every id goes through the same state machine
     * and guard rails as a single action (last admin, self); one failing id never stops the others. An id of another
     * college is reported exactly like an unknown id. One audit row per changed membership.
     */
    @Transactional
    public List<BulkItemResult> bulk(BulkMemberAction action, List<Long> membershipIds, String reason) {
        TenantContext ctx = lookup.requireOrganisation();
        if (membershipIds == null || membershipIds.isEmpty()) {
            throw new FieldValidationException("membershipIds", "must contain at least one id");
        }
        if (membershipIds.contains(null)) throw new FieldValidationException("membershipIds", "must not contain null");
        List<Long> ids = new ArrayList<>(new LinkedHashSet<>(membershipIds));
        if (ids.size() > MAX_BULK) {
            throw new FieldValidationException("membershipIds", "at most " + MAX_BULK + " memberships at a time");
        }
        String cleanReason = SpecSupport.hasText(reason) ? reason.trim() : null;
        if (cleanReason != null && cleanReason.length() > 500) {
            throw new FieldValidationException("reason", "must be 500 characters or fewer");
        }
        String extra = ", bulk" + (cleanReason == null ? "" : ", reason=" + cleanReason);

        long orgId = ctx.organisationId();
        Map<Long, Membership> found = memberships.findForBulk(ids, orgId).stream()
                .collect(Collectors.toMap(Membership::getId, m -> m));
        long admins = memberships.countByOrganisation_IdAndRoleAndStatus(orgId, MembershipRole.COLLEGE_ADMIN, MembershipStatus.ACTIVE);

        List<BulkItemResult> results = new ArrayList<>(ids.size());
        for (Long id : ids) {
            Membership m = found.get(id);
            if (m == null) {
                results.add(new BulkItemResult(id, false, "NOT_FOUND", "Membership not found"));
                continue;
            }
            boolean wasActiveAdmin = m.getRole() == MembershipRole.COLLEGE_ADMIN && m.getStatus() == MembershipStatus.ACTIVE;
            try {
                applyMove(m, action.target(), action.auditAction(), ctx, admins, extra);
            } catch (ConflictException e) {
                results.add(new BulkItemResult(id, false, e.reason(), e.getMessage()));
                continue;
            }
            // Keep the last-admin guard right for the rest of the batch.
            if (m.getRole() == MembershipRole.COLLEGE_ADMIN) {
                if (wasActiveAdmin) admins--;
                else if (m.getStatus() == MembershipStatus.ACTIVE) admins++;
            }
            results.add(new BulkItemResult(id, true, null, null));
        }
        return results;
    }

    @Transactional
    public MemberView changeDepartments(long id, List<Long> departmentIds) {
        TenantContext ctx = lookup.requireOrganisation();
        Membership m = lookup.membership(id);
        List<Long> ids = distinct(departmentIds);
        m.getRole().requireDepartmentCount(ids.size());
        Set<Department> depts = resolveDepartments(ids, ctx.organisationId());
        m.getDepartments().clear();
        m.getDepartments().addAll(depts);
        audit.record(ctx.userId(), ctx.organisationId(), AuditAction.MEMBER_DEPARTMENTS_CHANGED, "MEMBERSHIP", m.getId(),
                "role=" + m.getRole() + ", departments=" + depts.size());
        return MemberView.from(m, refs(m.getDepartments()));
    }

    // ---------------------------------------------------------------- list

    /**
     * College admin: all members of the organisation. Teacher: only STUDENT memberships in the teacher's own
     * departments. Filters: role, status, departmentId (an id of another organisation is a 404), q.
     */
    @Transactional(readOnly = true)
    public CursorPage<MemberView> list(MembershipRole role, MembershipStatus status, Long departmentId, String q,
                                       Long cursor, int limit) {
        TenantContext ctx = lookup.requireOrganisation();
        long orgId = ctx.organisationId();
        if (departmentId != null) lookup.department(departmentId);
        boolean teacherOnly = !ctx.has(MembershipRole.COLLEGE_ADMIN);
        Set<Long> teacherDepts = ctx.teacherDepartmentIds();
        if (teacherOnly && teacherDepts.isEmpty()) return new CursorPage<>(List.of(), null);

        Specification<Membership> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisation").get("id"), orgId));
            Join<Membership, User> user = userJoin(root, query);
            if (role != null) p.add(cb.equal(root.get("role"), role));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (departmentId != null) p.add(inDepartments(root, query, cb, Set.of(departmentId)));
            if (teacherOnly) {
                p.add(cb.equal(root.get("role"), MembershipRole.STUDENT));
                p.add(inDepartments(root, query, cb, teacherDepts));
            }
            if (SpecSupport.hasText(q)) {
                String like = SpecSupport.containsPattern(q);
                p.add(cb.or(
                        SpecSupport.containsIgnoreCase(cb, user.get("username"), like),
                        SpecSupport.containsIgnoreCase(cb, user.get("email"), like),
                        SpecSupport.containsIgnoreCase(cb, user.get("firstName"), like),
                        SpecSupport.containsIgnoreCase(cb, user.get("lastName"), like),
                        SpecSupport.containsIgnoreCase(cb, root.get("registrationNo"), like)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Membership> rows = CursorPaging.fetch(memberships, spec, cursor, limit);
        return CursorPaging.page(rows, limit, Membership::getId, page -> toViews(page));
    }

    @SuppressWarnings("unchecked")
    private static Join<Membership, User> userJoin(jakarta.persistence.criteria.Root<Membership> root,
                                                    jakarta.persistence.criteria.CriteriaQuery<?> query) {
        // Fetch the user in the same query (no N+1); a count query would not accept a fetch.
        if (query.getResultType() == Membership.class) return (Join<Membership, User>) root.<Membership, User>fetch("user", JoinType.INNER);
        return root.join("user", JoinType.INNER);
    }

    private static Predicate inDepartments(jakarta.persistence.criteria.Root<Membership> root,
                                           jakarta.persistence.criteria.CriteriaQuery<?> query,
                                           jakarta.persistence.criteria.CriteriaBuilder cb, Collection<Long> deptIds) {
        Subquery<Long> sub = query.subquery(Long.class);
        jakarta.persistence.criteria.Root<Membership> m2 = sub.from(Membership.class);
        Join<Membership, Department> d = m2.join("departments");
        sub.select(m2.<Long>get("id")).where(cb.equal(m2.get("id"), root.get("id")), d.get("id").in(deptIds));
        return cb.exists(sub);
    }

    /** One extra query loads the departments of the whole page. */
    private List<MemberView> toViews(List<Membership> page) {
        if (page.isEmpty()) return List.of();
        Map<Long, List<DepartmentRef>> byMembership = new HashMap<>();
        for (Object[] row : memberships.findDepartmentLinks(page.stream().map(Membership::getId).toList())) {
            byMembership.computeIfAbsent((Long) row[0], k -> new ArrayList<>()).add(new DepartmentRef((Long) row[1], (String) row[2]));
        }
        return page.stream().map(m -> MemberView.from(m, byMembership.getOrDefault(m.getId(), List.of()))).toList();
    }

    // ---------------------------------------------------------------- shared helpers

    /** Adds a membership to an existing or new college admin. Used by organisation create and application. */
    @Transactional
    public Membership addCollegeAdmin(User user, Organisation org, MembershipStatus status) {
        Membership m = newMembership(user, org, MembershipRole.COLLEGE_ADMIN, status, null, Set.of());
        memberships.save(m);
        return m;
    }

    public void requireNotPlatformAdmin(User user) {
        if (isPlatformAdmin(user)) {
            throw new ConflictException("Platform admin accounts cannot be members of a college");
        }
    }

    public static boolean isPlatformAdmin(User user) {
        return user.getRoles() != null && user.getRoles().stream().anyMatch(r -> "ADMIN".equals(r.getRoleName()));
    }

    /** Saves an ACTIVE membership (college admin "add member" and the bulk import). The caller checks the rules and audits. */
    @Transactional
    public Membership createActiveMembership(User user, long orgId, MembershipRole role, String registrationNo, Set<Department> depts) {
        Membership m = newMembership(user, organisations.getReferenceById(orgId), role, MembershipStatus.ACTIVE, registrationNo, depts);
        return memberships.save(m);
    }

    private static Membership newMembership(User user, Organisation org, MembershipRole role, MembershipStatus status,
                                            String registrationNo, Set<Department> depts) {
        Membership m = new Membership();
        m.setUser(user);
        m.setOrganisation(org);
        m.setRole(role);
        m.setStatus(status);
        m.setRegistrationNo(registrationNo);
        m.getDepartments().addAll(depts);
        return m;
    }

    private void requireFreeRegistrationNo(long orgId, String regNo) {
        if (memberships.existsRegistrationNo(orgId, regNo)) {
            throw new ConflictException("Registration number is already used in this college");
        }
    }

    private static List<Long> distinct(List<Long> ids) {
        if (ids == null) return List.of();
        if (ids.contains(null)) throw new FieldValidationException("departmentIds", "must not contain null");
        return new ArrayList<>(new LinkedHashSet<>(ids));
    }

    /** Departments of this organisation only; any other id is a 404, an archived department is a 409. */
    private Set<Department> resolveDepartments(List<Long> ids, long orgId) {
        if (ids.isEmpty()) return Set.of();
        Map<Long, Department> found = departments.findByIdInAndOrganisationId(ids, orgId).stream()
                .collect(Collectors.toMap(Department::getId, d -> d));
        for (Long id : ids) {
            if (id == null || !found.containsKey(id)) throw new NotFoundException("Department", id);
        }
        if (found.values().stream().anyMatch(d -> d.getStatus() == DepartmentStatus.ARCHIVED)) {
            throw new ConflictException("An archived department cannot be assigned");
        }
        return new LinkedHashSet<>(found.values());
    }

    private static List<DepartmentRef> refs(Collection<Department> depts) {
        return depts.stream().map(d -> new DepartmentRef(d.getId(), d.getName()))
                .sorted(Comparator.comparing(DepartmentRef::name)).toList();
    }
}
