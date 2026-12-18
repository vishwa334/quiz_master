package com.project.quizmasterbackend.dto;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Only the fields a new user may set. Ids, roles and account status are never taken from the client. */
@Getter
@Setter
@NoArgsConstructor
public class RegisterRequest {
    private String firstName;
    private String lastName;
    private String username;
    private String password;
    private String phoneNumber;
}
