package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.dto.MembershipView;
import com.project.quizmasterbackend.dto.UserResponse;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** "user" and "jwtToken" are what the React app has always read; the other fields are additive (Phase 3). */
@Getter
@Setter
@AllArgsConstructor
public class LoginResponse {
    private UserResponse user;
    private String jwtToken;
    private List<MembershipView> memberships;
    private Long activeOrganisationId;
    private boolean mustChangePassword;
    /** Phase 10: false until the person confirms the address; the app shows a banner (soft verification). */
    private boolean emailVerified;

    public LoginResponse(UserResponse user, String jwtToken) {
        this(user, jwtToken, List.of(), null, false, false);
    }
}
