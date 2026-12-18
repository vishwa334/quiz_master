package com.project.quizmasterbackend.models;

import com.project.quizmasterbackend.dto.UserResponse;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@AllArgsConstructor
public class LoginResponse {
    private UserResponse user;
    private String jwtToken;
}
