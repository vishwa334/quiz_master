package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.AuthToken;
import com.project.quizmasterbackend.models.AuthTokenPurpose;
import com.project.quizmasterbackend.repository.AuthTokenRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * One-time tokens for the links in password-reset and email-verification emails. The token is 32 random bytes (URL-safe text); only its
 * SHA-256 hash is stored, so a copy of the database cannot be used to take over an account, and the token is never logged. A token is
 * single use, expires (60 minutes for a reset, 72 hours for a verification) and is replaced by the next one requested for the same
 * purpose. Anything wrong with a token (unknown, used, replaced, expired) gives the same answer: 400 TOKEN_INVALID.
 */
@Service
public class AuthTokenService {

    public static final String INVALID_CODE = "TOKEN_INVALID";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AuthTokenRepository tokens;

    public AuthTokenService(AuthTokenRepository tokens) {
        this.tokens = tokens;
    }

    /** A new token for the user; older unused tokens of the same purpose stop working. @return the token to put in the email link */
    @Transactional
    public String issue(long userId, AuthTokenPurpose purpose, String requestedIp) {
        Instant now = Instant.now();
        tokens.invalidateOpen(userId, purpose, now);
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        AuthToken row = new AuthToken();
        row.setUserId(userId);
        row.setPurpose(purpose);
        row.setTokenHash(hash(raw));
        row.setCreatedAt(now);
        row.setExpiresAt(now.plus(purpose.validFor()));
        row.setRequestedIp(requestedIp == null ? null : requestedIp.length() > 45 ? requestedIp.substring(0, 45) : requestedIp);
        tokens.save(row);
        return raw;
    }

    /** Uses the token and returns whose it is; 400 TOKEN_INVALID when it is not valid. Call inside the transaction that acts on it. */
    @Transactional
    public long consume(String raw, AuthTokenPurpose purpose) {
        if (raw == null || raw.isBlank() || raw.length() > 200) throw invalid();
        String h = hash(raw.trim());
        if (tokens.markUsed(h, purpose, Instant.now()) != 1) throw invalid();
        return tokens.findByTokenHash(h).orElseThrow(AuthTokenService::invalid).getUserId();
    }

    /** Who a token belongs to and which of the accepted purposes it was issued for. */
    public record Consumed(long userId, AuthTokenPurpose purpose) {
    }

    /** Like {@link #consume} for a link that may be of any of the purposes (the one public verification page serves several). */
    @Transactional
    public Consumed consumeAny(String raw, AuthTokenPurpose... purposes) {
        if (raw == null || raw.isBlank() || raw.length() > 200) throw invalid();
        String h = hash(raw.trim());
        Instant now = Instant.now();
        for (AuthTokenPurpose p : purposes) {
            if (tokens.markUsed(h, p, now) == 1) {
                return new Consumed(tokens.findByTokenHash(h).orElseThrow(AuthTokenService::invalid).getUserId(), p);
            }
        }
        throw invalid();
    }

    /** Stops every unused token of the purpose for the user (after a password change, for example). */
    @Transactional
    public void invalidateOpen(long userId, AuthTokenPurpose purpose) {
        tokens.invalidateOpen(userId, purpose, Instant.now());
    }

    /** SHA-256 of the token as 64 hex characters. */
    public static String hash(String raw) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private static ApiException invalid() {
        return new ApiException(HttpStatus.BAD_REQUEST, INVALID_CODE, "This link is not valid any more. Ask for a new one.");
    }
}
