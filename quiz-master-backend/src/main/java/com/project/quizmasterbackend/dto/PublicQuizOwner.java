package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.OrganisationType;

/** Who published a public quiz. slug (the creator page link) is set for individual creators only; avatarUrl is their photo. */
public record PublicQuizOwner(OrganisationType type, String name, String slug, String avatarUrl) {
}
