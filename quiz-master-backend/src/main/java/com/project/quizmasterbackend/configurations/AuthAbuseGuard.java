package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.services.PublicRateLimiter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Locale;

/**
 * Slows down password guessing and account spam (SEC-15). Failed sign-ins are counted per address and account, per address, and per account
 * over a 15-minute window; one more attempt than the limit gets 429 RATE_LIMITED until the window ends, and a good sign-in clears the
 * person's own count. New accounts are limited per address per hour. Limits come from {@code app.auth.login-max-failures} (per address and
 * account; the whole address gets 10 times that, one account 4 times) and {@code app.auth.register-max-per-hour}; 0 switches a limit off.
 * Kept in memory like the other public limits (each server counts for itself). Behind a proxy set FORWARD_HEADERS_STRATEGY=framework so
 * the address is the visitor's, not the proxy's.
 */
@Component
public class AuthAbuseGuard {

    static final Duration LOGIN_WINDOW = Duration.ofMinutes(15);
    static final Duration REGISTER_WINDOW = Duration.ofHours(1);

    private final PublicRateLimiter limiter;
    private final int loginFailures;
    private final int registerPerHour;

    public AuthAbuseGuard(PublicRateLimiter limiter,
                          @Value("${app.auth.login-max-failures:8}") int loginFailures,
                          @Value("${app.auth.register-max-per-hour:20}") int registerPerHour) {
        this.limiter = limiter;
        this.loginFailures = loginFailures;
        this.registerPerHour = registerPerHour;
    }

    private static String account(String name) {
        return name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
    }

    /** Throws 429 when this address, this account or this pair has failed too often. */
    public void beforeLogin(String address, String username) {
        limiter.ensureBelow("login:ip:" + address, loginFailures * 10, LOGIN_WINDOW);
        limiter.ensureBelow("login:acct:" + account(username), loginFailures * 4, LOGIN_WINDOW);
        limiter.ensureBelow("login:pair:" + address + ":" + account(username), loginFailures, LOGIN_WINDOW);
    }

    public void loginFailed(String address, String username) {
        if (loginFailures <= 0) return;
        limiter.hit("login:ip:" + address, LOGIN_WINDOW);
        limiter.hit("login:acct:" + account(username), LOGIN_WINDOW);
        limiter.hit("login:pair:" + address + ":" + account(username), LOGIN_WINDOW);
    }

    public void loginSucceeded(String address, String username) {
        limiter.forget("login:pair:" + address + ":" + account(username));
        limiter.forget("login:acct:" + account(username));
    }

    /** Counts one new-account attempt of the address; throws 429 over the limit. */
    public void beforeRegister(String address) {
        if (registerPerHour > 0) limiter.check("register:ip:" + address, registerPerHour, REGISTER_WINDOW);
    }
}
