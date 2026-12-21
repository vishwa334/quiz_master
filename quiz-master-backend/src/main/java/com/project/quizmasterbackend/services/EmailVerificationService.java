package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.AuthTokenPurpose;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;

/**
 * Email verification (soft): a new account signs in at once and is asked to confirm its address; the confirmation link carries a
 * one-time token. When the platform setting requireVerifiedEmailToAttempt is on, an unverified person cannot start an exam
 * (409 EMAIL_NOT_VERIFIED); by default nobody is blocked.
 * <p>States of an address: UNVERIFIED (email_verified_at null) to VERIFIED by the link, by a reset link or by changing the temporary
 * password sent to it; back to UNVERIFIED when the address changes. Moved by the account's owner (and by the system).
 */
@Service
public class EmailVerificationService {

    public static final String NOT_VERIFIED = "EMAIL_NOT_VERIFIED";
    static final int REQUESTS_PER_HOUR = 3;
    static final int VERIFY_PER_QUARTER_HOUR = 20;

    private final UserRepository users;
    private final AuthTokenService tokens;
    private final AccountEmails accountEmails;
    private final AuditService audit;
    private final PublicRateLimiter limiter;
    private final PlatformSettings settings;
    private final TenantLookup lookup;
    private final EmailChangeService emailChange;

    public EmailVerificationService(UserRepository users, AuthTokenService tokens, AccountEmails accountEmails, AuditService audit,
                                    PublicRateLimiter limiter, PlatformSettings settings, TenantLookup lookup, EmailChangeService emailChange) {
        this.emailChange = emailChange;
        this.users = users;
        this.tokens = tokens;
        this.accountEmails = accountEmails;
        this.audit = audit;
        this.limiter = limiter;
        this.settings = settings;
        this.lookup = lookup;
    }

    /** The signed-in person asks for a new link: 3 an hour. 409 ALREADY_VERIFIED / NO_EMAIL when there is nothing to send. */
    @Transactional
    public void requestForCurrentUser(String ip) {
        long userId = lookup.context().userId();
        limiter.check("verify-request:user:" + userId, REQUESTS_PER_HOUR, Duration.ofHours(1));
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("User", userId));
        // A pending change of address: the person asks for the link to the new address again.
        if (emailChange.resend(user, ip)) return;
        if (user.isEmailVerified()) throw new ApiException(HttpStatus.CONFLICT, "ALREADY_VERIFIED", "Your email address is already confirmed.");
        if (!accountEmails.verification(user, ip)) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_EMAIL", "Your account has no valid email address to confirm.");
        }
    }

    /** Public: the link of the email. 400 TOKEN_INVALID for anything wrong with the token. */
    @Transactional
    public void verify(String token, String ip) {
        limiter.check("verify-email:ip:" + ip, VERIFY_PER_QUARTER_HOUR, Duration.ofMinutes(15));
        AuthTokenService.Consumed used = tokens.consumeAny(token, AuthTokenPurpose.EMAIL_VERIFY, AuthTokenPurpose.EMAIL_CHANGE);
        long userId = used.userId();
        if (used.purpose() == AuthTokenPurpose.EMAIL_CHANGE) {
            emailChange.complete(userId);
            return;
        }
        User user = users.findById(userId).orElseThrow(() -> new ApiException(HttpStatus.BAD_REQUEST, AuthTokenService.INVALID_CODE, "This link is not valid any more. Ask for a new one."));
        if (user.getEmailVerifiedAt() == null) {
            user.setEmailVerifiedAt(Instant.now());
            users.save(user);
            audit.record(userId, null, AuditAction.EMAIL_VERIFIED, "USER", userId, null);
        }
    }

    /** After the address of an account changed (college admin edited a member): unverified again and a new link to the new address. */
    @Transactional
    public void onEmailChanged(User user, Long actorUserId) {
        user.setEmailVerifiedAt(null);
        emailChange.cancel(user);
        users.save(user);
        tokens.invalidateOpen(user.getUserId(), AuthTokenPurpose.EMAIL_VERIFY);
        accountEmails.verification(user, null);
        audit.record(actorUserId, null, AuditAction.EMAIL_CHANGED, "USER", user.getUserId(), "verification reset");
    }

    /** A new account: the first verification link. */
    @Transactional
    public void onRegistered(User user, String ip) {
        accountEmails.verification(user, ip);
    }

    /** True once the person confirmed the address. */
    @Transactional(readOnly = true)
    public boolean isVerified(long userId) {
        return users.findById(userId).map(User::isEmailVerified).orElse(false);
    }

    /** Called where a participant starts a new attempt: 409 EMAIL_NOT_VERIFIED when the setting is on and the address is not confirmed. */
    @Transactional(readOnly = true)
    public void requireVerifiedToStart(long userId) {
        if (!settings.requireVerifiedEmailToAttempt()) return;
        if (!isVerified(userId)) {
            throw new ApiException(HttpStatus.CONFLICT, NOT_VERIFIED, "Please confirm your email address before starting an exam. Use the link we emailed you, or ask for a new one.");
        }
    }
}
