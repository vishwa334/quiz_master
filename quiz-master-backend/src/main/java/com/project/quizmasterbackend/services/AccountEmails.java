package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.models.AuthTokenPurpose;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.support.SpecSupport;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

/**
 * The emails about a person's own account: password reset, email verification, password-changed notice. All are critical (always
 * sent). They are queued after the change has committed (see MailAfterCommit). The link carries the one-time token; the token itself is never stored or logged (the outbox keeps the email text, which
 * is cleared once the email is sent, see EmailResultRecorder).
 */
@Component
public class AccountEmails {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    private final EmailService emails;
    private final MailAfterCommit mail;
    private final AuthTokenService tokens;
    private final String publicBaseUrl;

    public AccountEmails(EmailService emails, MailAfterCommit mail, AuthTokenService tokens, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.emails = emails;
        this.mail = mail;
        this.tokens = tokens;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** True when the account has an address mail can be sent to. */
    public static boolean reachable(User user) {
        return user != null && user.isActive() && EmailService.isValidAddress(user.getEmail());
    }

    public static String nameOf(User u) {
        return SpecSupport.hasText(u.getFirstName()) ? u.getFirstName().trim() : u.getUsername();
    }

    /** New reset token (older ones stop working) and the "password-reset" email. No-op when the account cannot receive email. */
    @Transactional
    public boolean passwordReset(User user, String requestedIp) {
        if (!reachable(user)) return false;
        String token = tokens.issue(user.getUserId(), AuthTokenPurpose.PASSWORD_RESET, requestedIp);
        mail.queue("password-reset", () -> emails.queue(new EmailRequest("password-reset", Map.of("recipientName", nameOf(user),
                "resetLink", publicBaseUrl + "/reset-password?token=" + token,
                "expiresInText", AuthTokenPurpose.PASSWORD_RESET.validForText()),
                user.getEmail(), nameOf(user), null, user.getUserId(), null)));
        return true;
    }

    /** New verification token (older ones stop working) and the "email-verify" email. No-op when the account cannot receive email. */
    @Transactional
    public boolean verification(User user, String requestedIp) {
        if (!reachable(user)) return false;
        String token = tokens.issue(user.getUserId(), AuthTokenPurpose.EMAIL_VERIFY, requestedIp);
        mail.queue("email-verify", () -> emails.queue(new EmailRequest("email-verify", Map.of("recipientName", nameOf(user),
                "verifyLink", publicBaseUrl + "/verify-email?token=" + token,
                "expiresInText", AuthTokenPurpose.EMAIL_VERIFY.validForText()),
                user.getEmail(), nameOf(user), null, user.getUserId(), null)));
        return true;
    }

    /** Phase 16.4: "a new device was registered" notice, queued after commit when a person's first key set of a device is activated (API security layer on only). */
    @Transactional
    public void newDevice(User user, String deviceLabel, java.time.Instant registeredAt) {
        if (!reachable(user)) return;
        mail.queue("device-new", () -> emails.queue(new EmailRequest("device-new", Map.of("recipientName", nameOf(user), "deviceLabel", deviceLabel,
                "registeredOn", registeredAt.atZone(IST).toLocalDate().toString(), "devicesLink", publicBaseUrl + "/my-devices"),
                user.getEmail(), nameOf(user), null, user.getUserId(), null)));
    }

    /** The security notice after a password changed (by the person or by a reset). */
    @Transactional
    public void passwordChanged(User user) {
        if (!reachable(user)) return;
        mail.queue("password-changed", () -> emails.queue(new EmailRequest("password-changed", Map.of("recipientName", nameOf(user),
                "changedOn", LocalDate.now(IST).toString(), "loginLink", publicBaseUrl + "/login"),
                user.getEmail(), nameOf(user), null, user.getUserId(), null)));
    }
}
