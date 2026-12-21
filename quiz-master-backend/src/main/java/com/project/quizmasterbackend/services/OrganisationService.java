package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CollegeApplicationRequest;
import com.project.quizmasterbackend.dto.CollegeApplicationResponse;
import com.project.quizmasterbackend.dto.CreateOrganisationRequest;
import com.project.quizmasterbackend.dto.CreateOrganisationResponse;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.OrgProfileRequest;
import com.project.quizmasterbackend.dto.OrganisationView;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SlugGenerator;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** Colleges: public application, creation and decisions by the platform admin, and the college's own profile. */
@Service
public class OrganisationService {

    private final OrganisationRepository organisations;
    private final MembershipRepository memberships;
    private final DepartmentRepository departments;
    private final UserProvisioningService provisioning;
    private final MembershipService membershipService;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final PublicQuizEvents publicEvents;
    private final MediaUrls mediaUrls;
    private final EmailVerificationService verification;

    public OrganisationService(OrganisationRepository organisations, MembershipRepository memberships,
                               DepartmentRepository departments, UserProvisioningService provisioning,
                               MembershipService membershipService, AuditService audit, TenantLookup lookup, PublicQuizEvents publicEvents, MediaUrls mediaUrls,
                               EmailVerificationService verification) {
        this.verification = verification;
        this.mediaUrls = mediaUrls;
        this.publicEvents = publicEvents;
        this.organisations = organisations;
        this.memberships = memberships;
        this.departments = departments;
        this.provisioning = provisioning;
        this.membershipService = membershipService;
        this.audit = audit;
        this.lookup = lookup;
    }

    // ---------------------------------------------------------------- public application

    /** Organisation APPLIED + applicant account (USER role) + COLLEGE_ADMIN membership PENDING. */
    @Transactional
    public CollegeApplicationResponse apply(CollegeApplicationRequest req) {
        CollegeApplicationRequest.Applicant a = req.applicant();
        User applicant = provisioning.createWithPassword(a.firstName(), a.lastName(), a.email(), a.username(), null, a.password());
        verification.onRegistered(applicant, null);
        Organisation org = newOrganisation(req.collegeName(), req.contactEmail(), req.contactPhone(), req.address(), OrganisationStatus.APPLIED);
        membershipService.addCollegeAdmin(applicant, org, MembershipStatus.PENDING);
        audit.record(applicant.getUserId(), org.getId(), AuditAction.ORG_APPLIED, "ORGANISATION", org.getId(), "name=" + org.getName());
        return new CollegeApplicationResponse(org.getId(), org.getStatus());
    }

    // ---------------------------------------------------------------- platform admin

    /** Creates an ACTIVE college and its college admin: a new account with a temporary password, or an existing one by email. */
    @Transactional
    public CreateOrganisationResponse create(CreateOrganisationRequest req) {
        long actor = lookup.context().userId();
        CreateOrganisationRequest.CollegeAdmin ca = req.collegeAdmin();
        User admin = provisioning.findByEmail(ca.email());
        String temporaryPassword = null;
        if (admin != null) {
            membershipService.requireNotPlatformAdmin(admin);
        } else {
            UserProvisioningService.Created created = provisioning.createWithTemporaryPassword(
                    ca.firstName(), ca.lastName(), ca.email(), ca.username());
            admin = created.user();
            temporaryPassword = created.temporaryPassword();
        }
        Organisation org = newOrganisation(req.name(), req.contactEmail(), req.contactPhone(), req.address(), OrganisationStatus.ACTIVE);
        org.setDecidedAt(Instant.now());
        org.setDecidedBy(actor);
        Membership m = membershipService.addCollegeAdmin(admin, org, MembershipStatus.ACTIVE);
        audit.record(actor, org.getId(), AuditAction.ORG_CREATED, "ORGANISATION", org.getId(), "name=" + org.getName());
        audit.record(actor, org.getId(), AuditAction.MEMBER_CREATED, "MEMBERSHIP", m.getId(), "role=" + MembershipRole.COLLEGE_ADMIN);
        return new CreateOrganisationResponse(OrganisationView.from(org),
                new CreateOrganisationResponse.CollegeAdminRef(admin.getUserId(), admin.getUsername()), temporaryPassword);
    }

    @Transactional(readOnly = true)
    public CursorPage<OrganisationView> list(OrganisationStatus status, String q, Long cursor, int limit) {
        Specification<Organisation> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("type"), OrganisationType.COLLEGE)); // creator workspaces have their own admin list
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (SpecSupport.hasText(q)) p.add(SpecSupport.containsIgnoreCase(cb, root.get("name"), SpecSupport.containsPattern(q)));
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Organisation> rows = CursorPaging.fetch(organisations, spec, cursor, limit);
        return CursorPaging.page(rows, limit, Organisation::getId, page -> {
            java.util.Map<Long, String> logos = mediaUrls.urlsOf(page.stream().map(Organisation::getLogoMediaId).toList());
            return page.stream().map(o -> OrganisationView.from(o, logos.get(o.getLogoMediaId()))).toList();
        });
    }

    /** Detail with counts of departments and ACTIVE teachers and students. */
    @Transactional(readOnly = true)
    public OrganisationView detail(long id) {
        Organisation o = find(id);
        return OrganisationView.from(o,
                departments.countByOrganisationIdAndStatus(id, DepartmentStatus.ACTIVE),
                memberships.countByOrganisation_IdAndRoleAndStatus(id, MembershipRole.TEACHER, MembershipStatus.ACTIVE),
                memberships.countByOrganisation_IdAndRoleAndStatus(id, MembershipRole.STUDENT, MembershipStatus.ACTIVE),
                mediaUrls.urlOf(o.getLogoMediaId()));
    }

    /** Approving also activates the applicant's PENDING college admin membership. */
    @Transactional
    public OrganisationView approve(long id) {
        Organisation o = decide(id, OrganisationStatus.ACTIVE, null, AuditAction.ORG_APPROVED);
        decidePendingAdmins(o, MembershipStatus.ACTIVE, AuditAction.MEMBER_APPROVED);
        return view(o);
    }

    @Transactional
    public OrganisationView reject(long id, String reason) {
        Organisation o = decide(id, OrganisationStatus.REJECTED, reason, AuditAction.ORG_REJECTED);
        decidePendingAdmins(o, MembershipStatus.REJECTED, AuditAction.MEMBER_REJECTED);
        return view(o);
    }

    @Transactional
    public OrganisationView suspend(long id, String reason) {
        return view(decide(id, OrganisationStatus.SUSPENDED, reason, AuditAction.ORG_SUSPENDED));
    }

    @Transactional
    public OrganisationView reactivate(long id) {
        return view(decide(id, OrganisationStatus.ACTIVE, null, AuditAction.ORG_REACTIVATED));
    }

    private Organisation decide(long id, OrganisationStatus next, String reason, AuditAction action) {
        long actor = lookup.context().userId();
        Organisation o = find(id);
        o.getStatus().requireMoveTo(next);
        o.setStatus(next);
        o.setStatusReason(SpecSupport.hasText(reason) ? reason.trim() : null);
        o.setDecidedAt(Instant.now());
        o.setDecidedBy(actor);
        audit.record(actor, o.getId(), action, "ORGANISATION", o.getId(), "name=" + o.getName());
        publicEvents.ownerStatusChanged(o.getId(), next == OrganisationStatus.ACTIVE, actor); // pins go, the home rows refresh
        return o;
    }

    private void decidePendingAdmins(Organisation o, MembershipStatus next, AuditAction action) {
        long actor = lookup.context().userId();
        for (Membership m : memberships.findByOrganisation_IdAndRoleAndStatus(o.getId(), MembershipRole.COLLEGE_ADMIN, MembershipStatus.PENDING)) {
            m.getStatus().requireMoveTo(next);
            m.setStatus(next);
            m.setDecidedAt(Instant.now());
            m.setDecidedBy(actor);
            audit.record(actor, o.getId(), action, "MEMBERSHIP", m.getId(), "role=" + m.getRole());
        }
    }

    // ---------------------------------------------------------------- college's own profile

    @Transactional(readOnly = true)
    public OrganisationView profile() {
        return view(find(lookup.organisationId()));
    }

    @Transactional
    public OrganisationView updateProfile(OrgProfileRequest req) {
        long orgId = lookup.organisationId();
        Organisation o = find(orgId);
        o.setName(req.name().trim());
        o.setContactEmail(req.contactEmail());
        o.setContactPhone(req.contactPhone());
        o.setAddress(req.address());
        audit.record(lookup.context().userId(), orgId, AuditAction.ORG_UPDATED, "ORGANISATION", orgId, "name=" + o.getName());
        return view(o);
    }

    // ---------------------------------------------------------------- helpers

    private OrganisationView view(Organisation o) {
        return OrganisationView.from(o, mediaUrls.urlOf(o.getLogoMediaId()));
    }

    private Organisation find(long id) {
        // The built-in platform organisation is not a college: it is never managed through the college endpoints.
        return organisations.findById(id).filter(o -> o.getType() != OrganisationType.PLATFORM)
                .orElseThrow(() -> new NotFoundException("Organisation", id));
    }

    private Organisation newOrganisation(String name, String contactEmail, String phone, String address, OrganisationStatus status) {
        Organisation o = new Organisation();
        o.setType(OrganisationType.COLLEGE);
        o.setName(name.trim());
        o.setSlug(SlugGenerator.unique(name, organisations::existsBySlug));
        o.setStatus(status);
        o.setContactEmail(contactEmail);
        o.setContactPhone(phone);
        o.setAddress(address);
        return organisations.save(o);
    }
}
