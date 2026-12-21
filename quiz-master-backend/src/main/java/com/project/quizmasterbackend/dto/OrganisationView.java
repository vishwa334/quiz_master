package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.OrganisationType;

import java.time.Instant;

/** Counts are only present on the detail view. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrganisationView(Long id, OrganisationType type, String name, String slug, OrganisationStatus status,
                               String contactEmail, String contactPhone, String address, String statusReason,
                               Instant createdAt, Instant decidedAt, Long decidedBy,
                               Long departments, Long teachers, Long students, String logoUrl) {

    public static OrganisationView from(Organisation o) {
        return from(o, null, null, null, null);
    }

    public static OrganisationView from(Organisation o, String logoUrl) {
        return from(o, null, null, null, logoUrl);
    }

    public static OrganisationView from(Organisation o, Long departments, Long teachers, Long students) {
        return from(o, departments, teachers, students, null);
    }

    /** logoUrl: the college logo's public address (null = none; the web app then shows the Quiz Master logo). */
    public static OrganisationView from(Organisation o, Long departments, Long teachers, Long students, String logoUrl) {
        return new OrganisationView(o.getId(), o.getType(), o.getName(), o.getSlug(), o.getStatus(),
                o.getContactEmail(), o.getContactPhone(), o.getAddress(), o.getStatusReason(),
                o.getCreatedAt(), o.getDecidedAt(), o.getDecidedBy(), departments, teachers, students, logoUrl);
    }
}
