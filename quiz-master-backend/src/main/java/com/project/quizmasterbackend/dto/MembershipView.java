package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.OrganisationType;

import java.util.Comparator;
import java.util.List;

/**
 * One of the caller's own memberships (login and /api/me). Departments must already be loaded.
 * organisationType (COLLEGE or INDIVIDUAL) and organisationSlug were added in Phase 5 (creator workspaces).
 */
public record MembershipView(Long membershipId, Long organisationId, String organisationName,
                             OrganisationStatus organisationStatus, MembershipRole role, MembershipStatus status,
                             String registrationNo, List<DepartmentRef> departments,
                             OrganisationType organisationType, String organisationSlug) {

    public static MembershipView from(Membership m) {
        List<DepartmentRef> depts = m.getDepartments().stream()
                .map(d -> new DepartmentRef(d.getId(), d.getName()))
                .sorted(Comparator.comparing(DepartmentRef::name)).toList();
        return new MembershipView(m.getId(), m.getOrganisation().getId(), m.getOrganisation().getName(),
                m.getOrganisation().getStatus(), m.getRole(), m.getStatus(), m.getRegistrationNo(), depts,
                m.getOrganisation().getType(), m.getOrganisation().getSlug());
    }
}
