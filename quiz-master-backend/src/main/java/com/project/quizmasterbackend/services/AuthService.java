package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.RegisterRequest;
import com.project.quizmasterbackend.dto.UserResponse;

import com.project.quizmasterbackend.models.LoginRequest;
import com.project.quizmasterbackend.models.LoginResponse;
import com.project.quizmasterbackend.models.User;

public interface AuthService {
    UserResponse registerUserService(RegisterRequest request) throws Exception;

    LoginResponse loginUserService(LoginRequest loginRequest) throws Exception;
}
