package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.configurations.AuthAbuseGuard;
import com.project.quizmasterbackend.dto.RegisterRequest;
import com.project.quizmasterbackend.dto.UserResponse;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.web.bind.annotation.*;

import com.project.quizmasterbackend.models.LoginRequest;
import com.project.quizmasterbackend.models.LoginResponse;
import com.project.quizmasterbackend.services.AuthService;

@RestController
@RequestMapping("/api")
public class AuthController {

    @Autowired
    AuthService authService;

    @Autowired
    AuthAbuseGuard guard;

    @PostMapping("/register")
    public UserResponse registerUser(@Valid @RequestBody RegisterRequest request, HttpServletRequest http) throws Exception {
        guard.beforeRegister(http.getRemoteAddr());
        return authService.registerUserService(request);
    }

    /** Wrong passwords are counted per address and account (see {@link AuthAbuseGuard}); too many get 429 before the password is even checked. */
    @PostMapping("/login")
    public LoginResponse loginUser(@Valid @RequestBody LoginRequest loginRequest, HttpServletRequest http) throws Exception {
        String address = http.getRemoteAddr();
        guard.beforeLogin(address, loginRequest.getUsername());
        try {
            LoginResponse response = authService.loginUserService(loginRequest);
            guard.loginSucceeded(address, loginRequest.getUsername());
            return response;
        } catch (BadCredentialsException | DisabledException e) {
            guard.loginFailed(address, loginRequest.getUsername());
            throw e;
        }
    }

}
