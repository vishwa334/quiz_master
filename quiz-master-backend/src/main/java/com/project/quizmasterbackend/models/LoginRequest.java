package com.project.quizmasterbackend.models;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
@lombok.NoArgsConstructor
public class LoginRequest {
    @NotBlank
    @jakarta.validation.constraints.Size(max = 255)
    private String username;
    @NotBlank
    @jakarta.validation.constraints.Size(max = 255)
    private String password;
}
