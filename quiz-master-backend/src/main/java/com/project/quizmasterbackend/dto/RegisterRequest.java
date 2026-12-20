package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.MembershipRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Only the fields a new user may set. Ids, roles and account status are never taken from the client. */
@Getter
@Setter
@NoArgsConstructor
public class RegisterRequest {
    @NotBlank
    @Size(max = 100)
    private String firstName;

    @Size(max = 100)
    private String lastName;

    @NotBlank
    @Size(min = 3, max = 100)
    @Pattern(regexp = "[A-Za-z0-9._@-]+", message = "may contain letters, digits and . _ @ - only")
    private String username;

    @NotBlank
    @Size(min = 8, max = 72, message = "must be 8 to 72 characters")
    @MaxUtf8Bytes
    private String password;

    @Size(max = 20)
    private String phoneNumber;

    /** Required for every new account; unique, case-insensitive. Also accepted as login name. */
    @NotBlank
    @Email
    @Size(max = 255)
    private String email;

    /** Optional: a department join code. With it the account also asks to join that college (membership PENDING). */
    @Size(max = 12)
    private String joinCode;

    /** STUDENT or TEACHER; required with joinCode. */
    private MembershipRole joinAs;

    /** Required when joinAs is STUDENT; unique within the college. */
    @Size(max = 50)
    private String registrationNo;
}
