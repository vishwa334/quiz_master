package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.AuthTokenPurpose;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.Map;

/**
 * A person changes their own email address. State machine of the address: CURRENT, then PENDING (the new address is stored next to the
 * current one and a one-time link is sent to it), then CURRENT again with the new address when the link is used (the person is verified
 * on the new address), or back to CURRENT unchanged when a newer request replaces it or the link expires. Moved only by the account's
 * owner (request needs the password); the old address gets a notice so a hijacked session cannot change it silently. The link works
 * through the same one-time token flow and the same public page as email verification (purpose EMAIL_CHANGE).
 */
@Service
public class EmailChangeService {

    static final int REQUESTS_PER_HOUR = 5;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final UserRepository users;
    private final AuthTokenService tokens;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final PasswordEncoder encoder;
    private final PublicRateLimiter limiter;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final String publicBaseUrl;

    public EmailChangeService(UserRepository users, AuthTokenService tokens, EmailService emails, MailAfterCommit mail, PasswordEncoder encoder,
                              PublicRateLimiter limiter, AuditService audit, TenantLookup lookup,
                              @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.users = users;
        this.tokens = tokens;
        this.emails = emails;
        this.mail = mail;
        this.encoder = encoder;
        this.limiter = limiter;
        this.audit = audit;
        this.lookup = lookup;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** Stores the new address as pending, sends the link to it and a notice to the old address. Limited to 5 requests an hour per person. */
    @Transactional
    public String request(String newEmailRaw, String currentPassword, String ip) {
        long userId = lookup.context().userId();
        limiter.check("email-change:user:" + userId, REQUESTS_PER_HOUR, Duration.ofHours(1));
        if (ip != null) limiter.check("email-change:ip:" + ip, REQUESTS_PER_HOUR * 4, Duration.ofHours(1));
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("User", userId));
        if (!encoder.matches(currentPassword, user.getPassword())) throw new FieldValidationException("currentPassword", "is incorrect");
        String next = newEmailRaw == null ? "" : newEmailRaw.trim();
        if (!EmailService.isValidAddress(next)) throw new FieldValidationException("newEmail", "is not a valid email address");
        if (next.equalsIgnoreCase(user.getEmail())) throw new FieldValidationException("newEmail", "is already your email address");
        if (users.existsByEmail(next)) throw new FieldValidationException("newEmail", "is used by another account");

        String oldAddress = user.getEmail();
        user.setPendingEmail(next);
        user.setPendingEmailAt(Instant.now());
        users.save(user);
        sendLink(user, ip);
        if (oldAddress != null && EmailService.isValidAddress(oldAddress)) {
            mail.queue("email-change-notice", () -> emails.queue(new EmailRequest("email-change-notice", Map.of("recipientName", AccountEmails.nameOf(user),
                    "newEmailMasked", mask(next), "requestedOn", LocalDate.now(IST).toString(), "loginLink", publicBaseUrl + "/login"),
                    oldAddress, AccountEmails.nameOf(user), null, userId, null)));
        }
        audit.record(userId, null, AuditAction.EMAIL_CHANGE_REQUESTED, "USER", userId, "pending until confirmed");
        return next;
    }

    /** A new link for the pending address (the person asked again). False when nothing is pending. */
    @Transactional
    public boolean resend(User user, String ip) {
        if (user.getPendingEmail() == null) return false;
        sendLink(user, ip);
        return true;
    }

    /** The link was used: the pending address becomes the address of the account and counts as confirmed. */
    @Transactional
    public void complete(long userId) {
        User user = users.findById(userId).orElseThrow(() -> invalid());
        String next = user.getPendingEmail();
        if (next == null) throw invalid();
        if (users.existsByEmail(next)) {
            user.setPendingEmail(null);
            user.setPendingEmailAt(null);
            users.save(user);
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "That address now belongs to another account, so it could not be used.");
        }
        user.setEmail(next);
        user.setEmailVerifiedAt(Instant.now());
        user.setPendingEmail(null);
        user.setPendingEmailAt(null);
        users.save(user);
        // A reset link sent to the old address must not work any more.
        tokens.invalidateOpen(userId, AuthTokenPurpose.PASSWORD_RESET);
        tokens.invalidateOpen(userId, AuthTokenPurpose.EMAIL_VERIFY);
        audit.record(userId, null, AuditAction.EMAIL_CHANGED, "USER", userId, "changed by the account owner");
    }

    /** Drops a pending change (the address was edited by a college admin meanwhile). */
    @Transactional
    public void cancel(User user) {
        if (user.getPendingEmail() == null) return;
        user.setPendingEmail(null);
        user.setPendingEmailAt(null);
        tokens.invalidateOpen(user.getUserId(), AuthTokenPurpose.EMAIL_CHANGE);
    }

    private void sendLink(User user, String ip) {
        String token = tokens.issue(user.getUserId(), AuthTokenPurpose.EMAIL_CHANGE, ip);
        String pending = user.getPendingEmail();
        mail.queue("email-verify", () -> emails.queue(new EmailRequest("email-verify", Map.of("recipientName", AccountEmails.nameOf(user),
                "verifyLink", publicBaseUrl + "/verify-email?token=" + token,
                "expiresInText", AuthTokenPurpose.EMAIL_CHANGE.validForText()),
                pending, AccountEmails.nameOf(user), null, user.getUserId(), null)));
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, AuthTokenService.INVALID_CODE, "This link is not valid any more. Ask for a new one.");
    }

    /** "ravi.k@example.com" becomes "r***@example.com" (the notice must not hand the whole new address to whoever reads the old mailbox). */
    static String mask(String address) {
        int at = address.indexOf('@');
        if (at <= 0) return "***";
        return address.substring(0, 1).toLowerCase(Locale.ROOT) + "***" + address.substring(at);
    }
}
