package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.User;

import java.time.Instant;
import java.util.List;

/** A member of the caller's organisation, as seen by a college admin or a teacher. */
public record MemberView(Long membershipId, Long userId, String username, String firstName, String lastName,
                         String email, MembershipRole role, MembershipStatus status, String registrationNo,
                         List<DepartmentRef> departments, Instant createdAt) {

    public static MemberView from(Membership m, List<DepartmentRef> departments) {
        User u = m.getUser();
        return new MemberView(m.getId(), u.getUserId(), u.getUsername(), u.getFirstName(), u.getLastName(), u.getEmail(),
                m.getRole(), m.getStatus(), m.getRegistrationNo(), departments, m.getCreatedAt());
    }
}
