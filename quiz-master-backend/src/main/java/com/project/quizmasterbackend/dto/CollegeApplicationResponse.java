package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.OrganisationStatus;

public record CollegeApplicationResponse(Long organisationId, OrganisationStatus status) {
}
