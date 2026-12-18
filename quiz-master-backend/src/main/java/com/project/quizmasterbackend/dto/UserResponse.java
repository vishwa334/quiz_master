package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.User;
import lombok.Getter;

import java.util.List;
import java.util.stream.Collectors;

/** Public view of a user: never contains the password hash. Field names match what the React app reads. */
@Getter
public class UserResponse {
    private final long userId;
    private final String firstName;
    private final String lastName;
    private final String username;
    private final String phoneNumber;
    private final String email;
    private final boolean active;
    private final List<RoleView> roles;

    private UserResponse(User user) {
        this.userId = user.getUserId();
        this.firstName = user.getFirstName();
        this.lastName = user.getLastName();
        this.username = user.getUsername();
        this.phoneNumber = user.getPhoneNumber();
        this.email = user.getEmail();
        this.active = user.isActive();
        this.roles = user.getRoles() == null ? List.of()
                : user.getRoles().stream().filter(r -> r != null).map(r -> new RoleView(r.getRoleName())).collect(Collectors.toList());
    }

    public static UserResponse from(User user) {
        return user == null ? null : new UserResponse(user);
    }

    @Getter
    public static class RoleView {
        private final String roleName;

        RoleView(String roleName) {
            this.roleName = roleName;
        }
    }
}
