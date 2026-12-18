package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.RegisterRequest;
import com.project.quizmasterbackend.dto.UserResponse;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import com.project.quizmasterbackend.models.LoginRequest;
import com.project.quizmasterbackend.models.LoginResponse;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.services.AuthService;

@RestController
@RequestMapping("/api")
public class AuthController {

    @Autowired
    AuthService authService;


    @PostMapping("/register")
    public UserResponse registerUser(@RequestBody RegisterRequest request) throws Exception {
        return authService.registerUserService(request);
    }

    @PostMapping("/login")
    public LoginResponse loginUser(@RequestBody LoginRequest loginRequest) throws Exception {
        return authService.loginUserService(loginRequest);
    }

}
