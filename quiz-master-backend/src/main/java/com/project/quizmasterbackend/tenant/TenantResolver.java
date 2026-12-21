package com.project.quizmasterbackend.tenant;

import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** Builds the TenantContext for a request from the database (two queries at most, no lazy loading afterwards). */
@Component
public class TenantResolver {

    private final OrganisationRepository organisations;
    private final MembershipRepository memberships;

    public TenantResolver(OrganisationRepository organisations, MembershipRepository memberships) {
        this.organisations = organisations;
        this.memberships = memberships;
    }

    @Transactional(readOnly = true)
    public TenantContext resolve(long userId, Long tokenOrganisationId) {
        if (tokenOrganisationId == null) return TenantContext.withoutOrganisation(userId);
        List<Membership> mine = memberships.findOfUserInOrganisation(userId, tokenOrganisationId);
        if (mine.isEmpty()) return TenantContext.withoutOrganisation(userId);
        Organisation org = mine.get(0).getOrganisation();
        return TenantContext.of(userId, org, mine);
    }
}
