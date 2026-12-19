package com.project.quizmasterbackend.controllers;

import com.project.quizmasterbackend.dto.ForgotPasswordRequest;
import com.project.quizmasterbackend.dto.ResetPasswordRequest;
import com.project.quizmasterbackend.dto.VerifyEmailRequest;
import com.project.quizmasterbackend.services.EmailVerificationService;
import com.project.quizmasterbackend.services.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * Forgotten password and email verification. forgot-password, reset-password and verify-email are public (no login; limited per
 * address and, for forgot-password, per account); verify-request is for the signed-in person. Answers are never cached.
 */
@RestController
@RequestMapping("/api")
public class AuthRecoveryController {

    /** The same answer for every account name, so nobody can learn which accounts exist. */
    static final Map<String, String> FORGOT_ANSWER = Map.of("status", "ACCEPTED",
            "message", "If an account matches, a link to choose a new password has been sent to its email address.");

    private final PasswordResetService passwords;
    private final EmailVerificationService verification;

    public AuthRecoveryController(PasswordResetService passwords, EmailVerificationService verification) {
        this.passwords = passwords;
        this.verification = verification;
    }

    @PostMapping("/auth/forgot-password")
    public ResponseEntity<Map<String, String>> forgot(@Valid @RequestBody ForgotPasswordRequest request, HttpServletRequest http) {
        passwords.request(request.usernameOrEmail(), http.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore()).body(FORGOT_ANSWER);
    }

    @PostMapping("/auth/reset-password")
    public ResponseEntity<Map<String, String>> reset(@Valid @RequestBody ResetPasswordRequest request) {
        passwords.reset(request.token(), request.newPassword());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status", "PASSWORD_RESET"));
    }

    @PostMapping("/auth/verify-email")
    public ResponseEntity<Map<String, String>> verify(@Valid @RequestBody VerifyEmailRequest request, HttpServletRequest http) {
        verification.verify(request.token(), http.getRemoteAddr());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(Map.of("status", "VERIFIED"));
    }

    @PostMapping("/me/email/verify-request")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Map<String, String>> verifyRequest(HttpServletRequest http) {
        verification.requestForCurrentUser(http.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore()).body(Map.of("status", "SENT"));
    }
}
