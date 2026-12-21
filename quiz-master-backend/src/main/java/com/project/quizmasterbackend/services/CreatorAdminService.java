package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.CreatorAdminView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.CreatorProfile;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.CreatorProfileRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Platform admin: the list of creators and their suspension. Uses the organisation state machine
 * ({@link OrganisationStatus}): ACTIVE to SUSPENDED and back; any other move is 409.
 */
@Service
public class CreatorAdminService {

    private final OrganisationRepository organisations;
    private final MembershipRepository memberships;
    private final CreatorProfileRepository profiles;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final PublicQuizEvents publicEvents;

    public CreatorAdminService(OrganisationRepository organisations, MembershipRepository memberships,
                               CreatorProfileRepository profiles, AuditService audit, TenantLookup lookup,
                               PublicQuizEvents publicEvents) {
        this.publicEvents = publicEvents;
        this.organisations = organisations;
        this.memberships = memberships;
        this.profiles = profiles;
        this.audit = audit;
        this.lookup = lookup;
    }

    /** Newest first, cursor = workspace id. q matches display name, link, owner username or owner email. */
    @Transactional(readOnly = true)
    public CursorPage<CreatorAdminView> list(OrganisationStatus status, String q, Long cursor, int limit) {
        Specification<Organisation> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("type"), OrganisationType.INDIVIDUAL));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (SpecSupport.hasText(q)) {
                String pattern = SpecSupport.containsPattern(q);
                Subquery<Long> owner = query.subquery(Long.class);
                var m = owner.from(Membership.class);
                var u = m.join("user");
                owner.select(m.get("id")).where(
                        cb.equal(m.get("organisation"), root),
                        cb.equal(m.get("role"), MembershipRole.CREATOR),
                        cb.or(SpecSupport.containsIgnoreCase(cb, u.get("username"), pattern),
                                SpecSupport.containsIgnoreCase(cb, u.get("email"), pattern)));
                p.add(cb.or(SpecSupport.containsIgnoreCase(cb, root.get("name"), pattern),
                        SpecSupport.containsIgnoreCase(cb, root.get("slug"), pattern),
                        cb.exists(owner)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<Organisation> rows = CursorPaging.fetch(organisations, spec, cursor, limit);
        return CursorPaging.page(rows, limit, Organisation::getId, this::views);
    }

    @Transactional
    public CreatorAdminView suspend(long id, String reason) {
        return views(List.of(decide(id, OrganisationStatus.SUSPENDED, reason, AuditAction.CREATOR_SUSPENDED))).get(0);
    }

    @Transactional
    public CreatorAdminView reactivate(long id) {
        return views(List.of(decide(id, OrganisationStatus.ACTIVE, null, AuditAction.CREATOR_REACTIVATED))).get(0);
    }

    private Organisation decide(long id, OrganisationStatus next, String reason, AuditAction action) {
        long actor = lookup.context().userId();
        Organisation o = organisations.findById(id)
                .filter(x -> x.getType() == OrganisationType.INDIVIDUAL)
                .orElseThrow(() -> new NotFoundException("Creator", id));
        o.getStatus().requireMoveTo(next);
        o.setStatus(next);
        o.setStatusReason(SpecSupport.hasText(reason) ? reason.trim() : null);
        o.setDecidedAt(Instant.now());
        o.setDecidedBy(actor);
        audit.record(actor, o.getId(), action, "ORGANISATION", o.getId(), "slug=" + o.getSlug());
        publicEvents.ownerStatusChanged(o.getId(), next == OrganisationStatus.ACTIVE, actor); // pins go, the home rows refresh
        return o;
    }

    /** Owners and profiles of the whole page in two queries. */
    private List<CreatorAdminView> views(List<Organisation> orgs) {
        if (orgs.isEmpty()) return List.of();
        List<Long> ids = orgs.stream().map(Organisation::getId).toList();
        Map<Long, User> owners = new HashMap<>();
        memberships.findCreatorOwners(ids).forEach(m -> owners.put(m.getOrganisation().getId(), m.getUser()));
        Map<Long, CreatorProfile> byId = new HashMap<>();
        profiles.findAllById(ids).forEach(p -> byId.put(p.getOrganisationId(), p));
        return orgs.stream().map(o -> {
            User owner = owners.get(o.getId());
            CreatorProfile p = byId.get(o.getId());
            return new CreatorAdminView(o.getId(), p == null ? o.getName() : p.getDisplayName(), o.getSlug(),
                    owner == null ? null : owner.getUsername(), owner == null ? null : owner.getEmail(),
                    o.getStatus(), o.getStatusReason(), o.getCreatedAt());
        }).toList();
    }
}
