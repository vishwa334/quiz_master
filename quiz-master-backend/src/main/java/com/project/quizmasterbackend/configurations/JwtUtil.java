package com.project.quizmasterbackend.configurations;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.function.Function;

@Service
public class JwtUtil {

    static final int MIN_SECRET_BYTES = 32;
    static final String ORG_CLAIM = "org";
    /** Phase 14b (SEC-02): who issued the token and who it is for; a token signed with the same secret for another purpose is refused. */
    static final String ISSUER = "quiz-master";
    static final String AUDIENCE = "quiz-master-web";
    /** Fingerprint of the password the token was issued under: changing or resetting the password ends every older token. */
    static final String PASSWORD_CLAIM = "pwv";

    private final SecretKey key;
    private final long expirationMs;

    public JwtUtil(@Value("${app.jwt.secret:}") String secret,
                   @Value("${app.jwt.expiration-ms:36000000}") long expirationMs) {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException("JWT_SECRET must be set and at least " + MIN_SECRET_BYTES + " bytes long");
        }
        this.key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
        this.expirationMs = expirationMs;
    }

    public String extractUsername(String token) {
        return extractClaim(token, Claims::getSubject);
    }

    public <T> T extractClaim(String token, Function<Claims, T> claimsResolver) {
        return claimsResolver.apply(extractAllClaims(token));
    }

    /** Throws io.jsonwebtoken.JwtException (expired, bad signature, malformed) or IllegalArgumentException. */
    private Claims extractAllClaims(String token) {
        return Jwts.parserBuilder().setSigningKey(key).requireIssuer(ISSUER).requireAudience(AUDIENCE).build().parseClaimsJws(token).getBody();
    }

    public String generateToken(UserDetails userDetails) {
        return generateToken(userDetails, null);
    }

    /** The optional "org" claim is the active organisation id; it is re-checked against the database on every request. */
    public String generateToken(UserDetails userDetails, Long organisationId) {
        long now = System.currentTimeMillis();
        var builder = Jwts.builder()
                .setSubject(userDetails.getUsername())
                .setIssuer(ISSUER)
                .setAudience(AUDIENCE)
                .setIssuedAt(new Date(now))
                .setExpiration(new Date(now + expirationMs));
        if (organisationId != null) builder.claim(ORG_CLAIM, organisationId);
        if (userDetails.getPassword() != null) builder.claim(PASSWORD_CLAIM, passwordFingerprint(userDetails.getPassword()));
        return builder.signWith(key).compact();
    }

    /** Null when the token carries no active organisation. */
    public Long extractOrganisationId(String token) {
        Object org = extractAllClaims(token).get(ORG_CLAIM);
        return org instanceof Number n ? Long.valueOf(n.longValue()) : null;
    }

    public boolean validateToken(String token, UserDetails userDetails) {
        Claims claims = extractAllClaims(token);
        return userDetails.getUsername().equals(claims.getSubject())
                && claims.getExpiration().after(new Date())
                && userDetails.isEnabled()
                && (userDetails.getPassword() == null || passwordFingerprint(userDetails.getPassword()).equals(claims.get(PASSWORD_CLAIM, String.class)));
    }

    /** A short one-way fingerprint of the stored password hash (the hash itself never goes into a token). */
    static String passwordFingerprint(String passwordHash) {
        try {
            byte[] digest = java.security.MessageDigest.getInstance("SHA-256").digest(passwordHash.getBytes(StandardCharsets.UTF_8));
            return java.util.Base64.getUrlEncoder().withoutPadding().encodeToString(java.util.Arrays.copyOf(digest, 12));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
