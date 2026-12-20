package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.AuthTokenPurpose;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Forgotten password: ask for a link, then choose a new password with it.
 * <ul>
 * <li>{@link #request} answers the same whether or not the account exists (the caller always shows the same message and status);
 * it is limited to 5 requests in 15 minutes per address and per account name, and an email is queued only for an active account with
 * an address.</li>
 * <li>{@link #reset} uses the one-time token (60 minutes, single use), applies the same password rule as changing a password
 * (8 to 72 characters), clears the "must change password" flag, counts the address as confirmed (the link went to it), and sends a
 * password-changed notice.</li>
 * </ul>
 */
@Service
public class PasswordResetService {

    static final int MAX_REQUESTS = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private final UserRepository users;
    private final AuthTokenService tokens;
    private final AccountEmails accountEmails;
    private final PasswordEncoder encoder;
    private final AuditService audit;
    private final PublicRateLimiter limiter;
    private final com.project.quizmasterbackend.apisec.DeviceService devices;

    public PasswordResetService(UserRepository users, AuthTokenService tokens, AccountEmails accountEmails, PasswordEncoder encoder,
                                AuditService audit, PublicRateLimiter limiter, com.project.quizmasterbackend.apisec.DeviceService devices) {
        this.devices = devices;
        this.users = users;
        this.tokens = tokens;
        this.accountEmails = accountEmails;
        this.encoder = encoder;
        this.audit = audit;
        this.limiter = limiter;
    }

    /** Counts the request against both limits first (429 when over), then queues the reset email if the account qualifies. */
    @Transactional
    public void request(String usernameOrEmail, String ip) {
        String name = usernameOrEmail == null ? "" : usernameOrEmail.trim();
        limiter.check("forgot:ip:" + ip, MAX_REQUESTS, WINDOW);
        limiter.check("forgot:account:" + name.toLowerCase(java.util.Locale.ROOT), MAX_REQUESTS, WINDOW);
        User user = find(name);
        if (user == null || !user.isActive()) return;
        if (accountEmails.passwordReset(user, ip)) {
            audit.record(user.getUserId(), null, AuditAction.PASSWORD_RESET_REQUESTED, "USER", user.getUserId(), null);
        }
    }

    @Transactional
    public void reset(String token, String newPassword) {
        long userId = tokens.consume(token, AuthTokenPurpose.PASSWORD_RESET);
        User user = users.findById(userId).filter(User::isActive)
                .orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, AuthTokenService.INVALID_CODE, "This link is not valid any more. Ask for a new one."));
        user.setPassword(encoder.encode(newPassword));
        user.setMustChangePassword(false);
        if (user.getEmailVerifiedAt() == null && AccountEmails.reachable(user)) user.setEmailVerifiedAt(Instant.now());
        users.save(user);
        tokens.invalidateOpen(userId, AuthTokenPurpose.PASSWORD_RESET);
        audit.record(userId, null, AuditAction.PASSWORD_RESET, "USER", userId, null);
        accountEmails.passwordChanged(user);
        // Phase 16.4: a reset switches every registered device key off in the same transaction (no effect while the API security layer is off).
        devices.revokeAllForUser(userId, "SYSTEM_PASSWORD_CHANGE");
    }

    /** Same lookup as signing in: username, else email (case-insensitive). */
    private User find(String name) {
        if (name.isEmpty() || name.length() > 255) return null;
        User user = users.findByUsername(name);
        if (user == null && name.contains("@")) user = users.findByEmail(name);
        return user;
    }
}
