package com.project.quizmasterbackend.dto;

import java.util.List;

/**
 * A member plus what the edit screen needs: the phone number and the user fields that cannot be changed here
 * (lockedFields: firstName, lastName, email, phone) because the person's account is shared with other colleges or is
 * a platform admin account. registrationNo stays editable.
 */
public record MemberDetailView(MemberView member, String phone, List<String> lockedFields) {
}
