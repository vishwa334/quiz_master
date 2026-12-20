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

    // ---- Phase 14b: tampering, expiry, alg=none, issuer/audience, password change

    private static User withPassword(String name, String hash) {
        User u = user(name);
        u.setPassword(hash);
        return u;
    }

    private static String b64(String json) {
        return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    @Test
    void anUnsignedTokenWithAlgNoneIsRefused() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        String unsigned = io.jsonwebtoken.Jwts.builder().setSubject("admin").setIssuer("quiz-master").setAudience("quiz-master-web")
                .setExpiration(new java.util.Date(System.currentTimeMillis() + 60_000)).compact();
        assertThatThrownBy(() -> jwt.extractUsername(unsigned)).isInstanceOf(JwtException.class);
        // the same thing written by hand: header {"alg":"none"}, a payload of my choosing, an empty signature
        String handMade = b64("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "." + b64("{\"sub\":\"admin\",\"iss\":\"quiz-master\",\"aud\":\"quiz-master-web\",\"exp\":9999999999}") + ".";
        assertThatThrownBy(() -> jwt.extractUsername(handMade)).isInstanceOf(JwtException.class);
        // and with the algorithm name in odd case or a blank signature part
        String odd = b64("{\"alg\":\"NoNe\"}") + "." + b64("{\"sub\":\"admin\"}") + ".AAAA";
        assertThatThrownBy(() -> jwt.extractUsername(odd)).isInstanceOf(JwtException.class);
    }

    @Test
    void aChangedPayloadOrSignatureIsRefused() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        String token = jwt.generateToken(user("alice"), 5L);
        String[] parts = token.split("\\.");
        String promoted = parts[0] + "." + b64("{\"sub\":\"admin\",\"iss\":\"quiz-master\",\"aud\":\"quiz-master-web\",\"org\":9,\"exp\":9999999999}") + "." + parts[2];
        assertThatThrownBy(() -> jwt.extractUsername(promoted)).isInstanceOf(JwtException.class);
        String flipped = parts[0] + "." + parts[1] + "." + (parts[2].charAt(0) == 'A' ? "B" : "A") + parts[2].substring(1);
        assertThatThrownBy(() -> jwt.extractUsername(flipped)).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwt.extractUsername("not-a-token")).isInstanceOf(JwtException.class);
        assertThatThrownBy(() -> jwt.extractUsername("a.b.c")).isInstanceOf(JwtException.class);
    }

    @Test
    void anExpiredTokenIsRefused() {
        JwtUtil jwt = new JwtUtil(SECRET, -1_000);
        String expired = jwt.generateToken(user("alice"));
        assertThatThrownBy(() -> jwt.extractUsername(expired)).isInstanceOf(io.jsonwebtoken.ExpiredJwtException.class);
    }

    @Test
    void aTokenForAnotherIssuerOrAudienceIsRefused() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        javax.crypto.SecretKey key = io.jsonwebtoken.security.Keys.hmacShaKeyFor(SECRET.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        long exp = System.currentTimeMillis() + 60_000;
        String otherIssuer = io.jsonwebtoken.Jwts.builder().setSubject("alice").setIssuer("someone-else").setAudience("quiz-master-web")
                .setExpiration(new java.util.Date(exp)).signWith(key).compact();
        String otherAudience = io.jsonwebtoken.Jwts.builder().setSubject("alice").setIssuer("quiz-master").setAudience("another-app")
                .setExpiration(new java.util.Date(exp)).signWith(key).compact();
        String neither = io.jsonwebtoken.Jwts.builder().setSubject("alice").setExpiration(new java.util.Date(exp)).signWith(key).compact();
        for (String t : new String[]{otherIssuer, otherAudience, neither}) {
            assertThatThrownBy(() -> jwt.extractUsername(t)).isInstanceOf(JwtException.class);
        }
    }

    @Test
    void aTokenStopsWorkingWhenThePasswordChanges() {
        JwtUtil jwt = new JwtUtil(SECRET, 60_000);
        String token = jwt.generateToken(withPassword("alice", "$2a$10$oldhasholdhasholdhasholdhasholdhasholdhasholdhash"));
        assertThat(jwt.validateToken(token, withPassword("alice", "$2a$10$oldhasholdhasholdhasholdhasholdhasholdhasholdhash"))).isTrue();
        assertThat(jwt.validateToken(token, withPassword("alice", "$2a$10$newhashnewhashnewhashnewhashnewhashnewhashnewhash"))).isFalse();
        // the hash itself is never in the token
        String payload = new String(java.util.Base64.getUrlDecoder().decode(token.split("\\.")[1]), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(payload).doesNotContain("oldhash").contains("\"iss\":\"quiz-master\"").contains("\"aud\":\"quiz-master-web\"");
    }
}
