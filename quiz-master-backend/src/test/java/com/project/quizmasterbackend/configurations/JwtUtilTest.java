package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.models.User;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.*;

class JwtUtilTest {

    private static final String SECRET = "0123456789abcdef0123456789abcdef-test";

    private static User user(String name) {
        User u = new User();
        u.setUsername(name);
        u.setActive(true);
        return u;
    }

    @Test
    void rejectsMissingOrShortSecret() {
        assertThatThrownBy(() -> new JwtUtil("", 1000)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new JwtUtil("exam-portal", 1000)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void roundTripValidates() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        String token = jwt.generateToken(user("alice"));
        assertThat(jwt.extractUsername(token)).isEqualTo("alice");
        assertThat(jwt.validateToken(token, user("alice"))).isTrue();
        assertThat(jwt.validateToken(token, user("bob"))).isFalse();
    }

    @Test
    void tokenSignedWithOtherSecretIsRejected() {
        String forged = new JwtUtil("another-secret-another-secret-123456", 60_000).generateToken(user("admin"));
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        assertThatThrownBy(() -> jwt.extractUsername(forged)).isInstanceOf(JwtException.class);
    }

    @Test
    void disabledUserTokenIsInvalid() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        String token = jwt.generateToken(user("alice"));
        User disabled = user("alice");
        disabled.setActive(false);
        assertThat(jwt.validateToken(token, disabled)).isFalse();
    }

    @Test
    void organisationClaimRoundTripsAndIsOptional() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        assertThat(jwt.extractOrganisationId(jwt.generateToken(user("alice")))).isNull();
        String token = jwt.generateToken(user("alice"), 42L);
        assertThat(jwt.extractOrganisationId(token)).isEqualTo(42L);
        assertThat(jwt.extractUsername(token)).isEqualTo("alice");
        assertThat(jwt.validateToken(token, user("alice"))).isTrue();
    }
}
