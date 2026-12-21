package com.project.quizmasterbackend.dto;

/** organisationId null = work without an active organisation. */
public record SwitchOrganisationRequest(Long organisationId) {
}
