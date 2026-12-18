package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.User;

import java.time.Instant;
import java.util.List;

public record AdminUserView(Long userId, String username, String email, String firstName, String lastName,
                            String phoneNumber, boolean active, boolean mustChangePassword, Instant createdAt,
                            List<String> roles) {

    public static AdminUserView from(User u) {
        List<String> roles = u.getRoles() == null ? List.of()
                : u.getRoles().stream().map(r -> r.getRoleName()).sorted().toList();
        return new AdminUserView(u.getUserId(), u.getUsername(), u.getEmail(), u.getFirstName(), u.getLastName(),
                u.getPhoneNumber(), u.isActive(), u.isMustChangePassword(), u.getCreatedAt(), roles);
    }
}
