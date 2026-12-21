package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AuthAbuseGuardTest {

    private final AtomicLong now = new AtomicLong(5_000_000);

    private AuthAbuseGuard guard(int loginFailures, int registerPerHour) {
        return new AuthAbuseGuard(new PublicRateLimiter(30, now::get), loginFailures, registerPerHour);
    }

    private static void failTimes(AuthAbuseGuard g, int n, String ip, String user) {
        for (int i = 0; i < n; i++) {
            g.beforeLogin(ip, user);
            g.loginFailed(ip, user);
        }
    }

    @Test
    void aPersonIsLockedOutOfOneAccountFromOneAddressAfterTooManyFailures() {
        AuthAbuseGuard g = guard(3, 0);
        failTimes(g, 3, "1.1.1.1", "Alice");
        assertThatThrownBy(() -> g.beforeLogin("1.1.1.1", "alice")).isInstanceOfSatisfying(ApiException.class, e -> assertThat(e.status().value()).isEqualTo(429));
        g.beforeLogin("2.2.2.2", "alice");   // the same account from elsewhere: not locked by this address alone
        g.beforeLogin("1.1.1.1", "bob");     // another account from the same address
    }

    @Test
    void aGoodSignInClearsTheFailuresOfThatPersonOnly() {
        AuthAbuseGuard g = guard(3, 0);
        failTimes(g, 2, "1.1.1.1", "alice");
        g.loginSucceeded("1.1.1.1", "alice");
        failTimes(g, 2, "1.1.1.1", "alice"); // would be the fourth failure without the reset
        g.beforeLogin("1.1.1.1", "alice");
    }

    @Test
    void oneAddressGuessingManyAccountsIsStoppedByTheAddressLimit() {
        AuthAbuseGuard g = guard(2, 0); // 20 failures per address
        for (int i = 0; i < 20; i++) failTimes(g, 1, "9.9.9.9", "user" + i);
        assertThatThrownBy(() -> g.beforeLogin("9.9.9.9", "someone-new")).isInstanceOf(ApiException.class);
        g.beforeLogin("8.8.8.8", "someone-new");
    }

    @Test
    void manyAddressesGuessingOneAccountAreStoppedByTheAccountLimit() {
        AuthAbuseGuard g = guard(2, 0); // 8 failures per account in all
        for (int i = 0; i < 8; i++) failTimes(g, 1, "10.0.0." + i, "victim");
        assertThatThrownBy(() -> g.beforeLogin("10.0.1.1", "victim")).isInstanceOf(ApiException.class);
    }

    @Test
    void theLimitEndsWithTheWindowAndZeroSwitchesItOff() {
        AuthAbuseGuard g = guard(2, 0);
        failTimes(g, 2, "1.1.1.1", "alice");
        assertThatThrownBy(() -> g.beforeLogin("1.1.1.1", "alice")).isInstanceOf(ApiException.class);
        now.addAndGet(15 * 60_000 + 1);
        g.beforeLogin("1.1.1.1", "alice");
        AuthAbuseGuard off = guard(0, 0);
        failTimes(off, 500, "1.1.1.1", "alice");
        for (int i = 0; i < 500; i++) off.beforeRegister("1.1.1.1");
    }

    @Test
    void newAccountsAreLimitedPerAddressPerHour() {
        AuthAbuseGuard g = guard(0, 3);
        for (int i = 0; i < 3; i++) g.beforeRegister("1.1.1.1");
        assertThatThrownBy(() -> g.beforeRegister("1.1.1.1")).isInstanceOf(ApiException.class);
        g.beforeRegister("2.2.2.2");
        now.addAndGet(3_600_001);
        g.beforeRegister("1.1.1.1");
    }
}
