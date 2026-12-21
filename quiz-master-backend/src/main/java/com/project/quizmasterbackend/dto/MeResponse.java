package com.project.quizmasterbackend.dto;

import java.util.List;

public record MeResponse(UserResponse user, List<MembershipView> memberships, Long activeOrganisationId,
                         boolean mustChangePassword, boolean emailVerified, String pendingEmail) {
}
