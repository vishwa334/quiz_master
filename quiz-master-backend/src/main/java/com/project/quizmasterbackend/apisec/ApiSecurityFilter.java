package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.exceptions.ApiError;
import com.project.quizmasterbackend.models.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.web.servlet.MultipartProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;

/**
 * The server side of qm-sec/1 (spec 6.2 request flow, 7.1 response flow, 11 idempotency). It sits after the sign-in and password-change filters and before
 * authorisation, looks the route up in {@link PolicyTable}, and for a signed-in person on a protected route:
 * checks the envelope, the clock window, the device keys, the signature (BEFORE the nonce is stored), the nonce, decrypts the body and hands the controller
 * a plain request; then seals the answer (signed, and locked for the encrypted group) with the server key.
 *
 * <p><b>Inert while switched off.</b> This bean exists only when {@code security.api.enabled=true}; the first line of the filter also returns at once if the
 * switch is off. Nothing is buffered, no header is touched and no table is written in that state.
 */
@Component
@ConditionalOnProperty(prefix = "security.api", name = "enabled", havingValue = "true")
public class ApiSecurityFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(ApiSecurityFilter.class);
    static final long ROTATE_ADVICE_MILLIS = 7L * 24 * 3600 * 1000;
    static final String AUDIT_SEALED_CALL = "SEALED_CALL";
    static final String AUDIT_IDEM_TAKEOVER = "IDEMPOTENCY_TAKEOVER";

    private final QmSecProperties config;
    private final SecuritySettings settings;
    private final ServerKeyProvider keys;
    private final ResponseSealer sealer;
    private final ClientKeyCache keyCache;
    private final ReplayStore replay;
    private final IdempotencyStore idempotency;
    private final SecurityAuditLog audit;
    private final QmSecAlerts alerts;
    private final FailureGuard guard;
    private final ObjectMapper mapper;
    private final Clock clock;
    private final ObjectProvider<MultipartProperties> multipart;

    public ApiSecurityFilter(QmSecProperties config, SecuritySettings settings, ServerKeyProvider keys, ResponseSealer sealer, ClientKeyCache keyCache,
                             ReplayStore replay, IdempotencyStore idempotency, SecurityAuditLog audit, QmSecAlerts alerts, FailureGuard guard, ObjectMapper mapper,
                             Clock apiSecurityClock, ObjectProvider<MultipartProperties> multipart) {
        this.config = config;
        this.settings = settings;
        this.keys = keys;
        this.sealer = sealer;
        this.keyCache = keyCache;
        this.replay = replay;
        this.idempotency = idempotency;
        this.audit = audit;
        this.alerts = alerts;
        this.guard = guard;
        this.mapper = mapper;
        this.clock = apiSecurityClock;
        this.multipart = multipart;
    }

    /** Everything the response side needs to know about one request. */
    private static final class Ctx {
        String method;
        String path;
        String query;
        PolicyTable.Entry entry;
        boolean enforce;
        long userId = -1;
        RequestEnvelope env;
        String ckidEcho;
        String ridEcho;
        String cekid;
        RSAPublicKey cekPub;
        boolean rotateDue;
        boolean sealResponses;
        UUID idemKey;
        boolean head;
        IdempotencyStore.Decision pendingReplay;

        int group() {
            return entry == null ? 3 : entry.g();
        }
    }

    /** The answer the filter itself writes, and how. */
    private static final class Answer {
        int status;
        String contentType;
        byte[] body;
        final Map<String, String> extra = new LinkedHashMap<>();
    }

    // ================================================================ entry point

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (!config.enabled() || "OPTIONS".equals(req.getMethod())) {
            chain.doFilter(req, res);
            return;
        }
        boolean hasEnvelope = !Collections.list(req.getHeaders(QmSecHeaders.VERSION)).isEmpty();
        String path;
        try {
            path = Canonicalizer.path(req.getRequestURI());
        } catch (SecException e) {
            if (hasEnvelope) {
                writeUnsigned(res, e);
                return;
            }
            chain.doFilter(req, res);                       // not a route of ours; the firewall and the controllers answer as before
            return;
        }
        boolean head = "HEAD".equals(req.getMethod());
        String method = head ? "GET" : req.getMethod();
        try {
            method = Canonicalizer.method(method);
        } catch (SecException e) {
            if (hasEnvelope) {
                writeUnsigned(res, e);
                return;
            }
            chain.doFilter(req, res);
            return;
        }
        SecuritySettings.Effective eff = settings.effectiveCached();
        Optional<PolicyTable.Entry> matched = PolicyTable.match(method, path, eff.autosaveSignOnly());
        if (matched.isEmpty() || PolicyTable.NONE.equals(matched.get().req())) {
            chain.doFilter(req, res);                       // excluded and security routes: nothing to check here
            return;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof User user)) {
            chain.doFilter(req, res);                       // step 3: authorisation answers 401
            return;
        }
        Ctx c = new Ctx();
        c.method = method;
        c.path = path;
        c.entry = matched.get();
        c.userId = user.getUserId();
        c.head = head;
        c.enforce = QmSecProperties.ENFORCE.equals(c.group() == 1 ? eff.modeGroup1() : eff.modeGroup2());
        try {
            c.query = Canonicalizer.query(req.getQueryString());
        } catch (SecException e) {
            if (hasEnvelope || c.enforce) {
                writeUnsigned(res, hasEnvelope ? e : new SecException(SecCode.SEC_REQUIRED));
                return;
            }
            chain.doFilter(req, res);
            return;
        }
        c.ckidEcho = echo(req, QmSecHeaders.CKID, QmSec.CLIENT_SIG_KEY_ID::matcher);
        c.ridEcho = echo(req, QmSecHeaders.RID, QmSec.UUID_V4::matcher);
        try {
            run(req, res, chain, c, hasEnvelope);
        } catch (SecException e) {
            refuse(res, c, e);
        } catch (DataAccessException e) {
            log.error("QMSEC store unavailable: {}", e.getClass().getSimpleName());
            writeUnavailable(res);                         // spec 10.3: fail closed, no SEC_ code, no bypass
        }
    }

    private void run(HttpServletRequest req, HttpServletResponse res, FilterChain chain, Ctx c, boolean hasEnvelope) throws ServletException, IOException {
        int wait = guard.blockedSeconds(c.userId);
        if (wait > 0 && !isDeferred(c)) throw new SecException(SecCode.SEC_RATE_LIMITED, null, wait);
        if (isDeferred(c)) {                               // activate / rotate: the controller verifies with the device state it needs; the filter seals the answer
            c.sealResponses = true;
            forwardSealed(req, res, chain, c, req);
            return;
        }
        if (c.head) {                                      // a HEAD request has no sealed form (spec 4.3): it is allowed only where nothing is enforced
            if (c.enforce) throw new SecException(SecCode.SEC_REQUIRED);
            chain.doFilter(req, res);
            return;
        }
        HttpServletRequest forward = req;
        if (!hasEnvelope) {
            if (c.enforce) throw new SecException(SecCode.SEC_REQUIRED);                     // DG-1 (spec 6.2 step 4)
            logOnly(c, new SecException(SecCode.SEC_REQUIRED));
            forward = plainWithIdempotency(req, c);
            if (c.idemKey == null && c.pendingReplay == null) {
                chain.doFilter(req, res);
                return;
            }
        } else {
            forward = verify(req, c);
        }
        forwardSealed(req, res, chain, c, forward);
    }

    /** activate and rotate: POST /api/security/devices/{id}/activate|rotate. */
    private static boolean isDeferred(Ctx c) {
        String p = c.entry.p();
        return p.startsWith("/api/security/devices/") && (p.endsWith("/activate") || p.endsWith("/rotate"));
    }

    // ================================================================ request side (spec 6.2)

    private HttpServletRequest verify(HttpServletRequest req, Ctx c) throws IOException {
        Function<String, List<String>> headers = n -> Collections.list(req.getHeaders(n));
        RequestEnvelope env = RequestEnvelope.parse(headers);                                  // steps 5 and 6
        c.env = env;
        c.sealResponses = true;
        c.ckidEcho = env.ckid();
        c.ridEcho = env.rid();
        boolean es = PolicyTable.ES.equals(c.entry.res());
        if (es && env.cekid() == null) soft(c, new SecException(SecCode.SEC_REQUIRED));       // DG-3

        // step 7: size, before any RSA work
        boolean multipartBody = env.contentType() != null && env.contentType().startsWith("multipart/");
        long limit = (multipartBody ? config.maxMultipartBytes() : config.maxBodyBytes()) + (env.encrypted() && !multipartBody ? 16 : 0);
        byte[] body = readCapped(req, limit);
        String httpType = req.getContentType();
        if (env.encrypted()) {
            if (httpType == null || !httpType.toLowerCase().startsWith(QmSec.ENCRYPTED_CONTENT_TYPE)) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
        } else if (body.length > 0) {
            if (env.contentType() == null || !env.contentType().equals(httpType)) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
        } else if (env.contentType() != null) {
            throw new SecException(SecCode.SEC_ENVELOPE_INVALID);
        }
        if (PolicyTable.ES.equals(c.entry.req()) && !env.encrypted() && body.length > 0) soft(c, new SecException(SecCode.SEC_REQUIRED));   // DG-2

        long now = clock.millis();                                                              // step 8
        if (Math.abs(env.ts() - now) > config.clockSkewSeconds() * 1000L) {
            soft(c, new SecException(SecCode.SEC_STALE, Map.of("serverTime", Long.toString(now))));
        }
        ServerKey encKey = null;                                                                // step 9
        if (env.encrypted()) {
            encKey = keys.encKey(env.kid()).orElse(null);
            if (encKey == null) throw new SecException(SecCode.SEC_KEY_ROTATE, Map.of("currentKid", keys.currentEncKey().kid()));
        }
        ClientKeyCache.Key sigKey = keyCache.signingKey(env.ckid()).filter(k -> k.userId() == c.userId).orElse(null);
        if (sigKey == null) soft(c, new SecException(SecCode.SEC_DEVICE_NOT_REGISTERED));
        if (env.cekid() != null) {
            final ClientKeyCache.Key sk = sigKey;
            ClientKeyCache.Key encClient = keyCache.encryptionKey(env.cekid())
                    .filter(k -> k.userId() == c.userId && (sk == null || k.deviceId().equals(sk.deviceId()))).orElse(null);
            if (encClient == null) soft(c, new SecException(SecCode.SEC_DEVICE_NOT_REGISTERED));
            else {
                c.cekid = env.cekid();
                c.cekPub = encClient.publicKey();
            }
        }
        CanonicalString canonical = env.canonical(c.method, c.path, c.query, body);              // step 10
        boolean verified = false;
        if (sigKey != null) {
            if (QmSecCrypto.pssVerify(sigKey.publicKey(), canonical.bytes(), env.sig())) verified = true;
            else soft(c, new SecException(SecCode.SEC_SIGNATURE_INVALID));
        }
        if (verified) {                                                                         // step 11, only now (TM-1)
            Instant expires = Instant.ofEpochMilli(Math.max(env.ts(), now)).plusSeconds(config.clockSkewSeconds() + 60L);
            if (!replay.firstSeen(env.nonceHash(), env.ckid(), expires)) soft(c, new SecException(SecCode.SEC_REPLAY));
            else {
                keyCache.touch(sigKey);
                c.rotateDue = sigKey.expiresAtMillis() - now < ROTATE_ADVICE_MILLIS;
                if (c.entry.idem() || c.entry.p().startsWith("/api/payments/demo/")) auditEvidence(c, canonical);
            }
        }
        byte[] plain = body;                                                                    // step 12
        if (env.encrypted()) plain = QmSecCrypto.decryptPayload(encKey.privateKey(), env.ek(), env.iv(), canonical.aad(), body);
        if ((plain.length == 0) != (env.contentType() == null)) throw new SecException(SecCode.SEC_ENVELOPE_INVALID);

        beginIdempotency(req, c, plain, headers);                                                // step 13
        if (!env.encrypted() && body.length == 0) return req;
        return new SealedRequest(req, plain, env.contentType(), maxFileSize());                  // step 14
    }

    /** Idempotency-Key on a request without an envelope (report-only only): the key still protects against a double action. */
    private HttpServletRequest plainWithIdempotency(HttpServletRequest req, Ctx c) throws IOException {
        if (!c.entry.idem()) return req;
        List<String> values = Collections.list(req.getHeaders(QmSecHeaders.IDEMPOTENCY_KEY));
        if (values.isEmpty()) return req;
        Function<String, List<String>> headers = n -> Collections.list(req.getHeaders(n));
        byte[] body = readCapped(req, config.maxBodyBytes());
        beginIdempotency(req, c, body, headers);
        return new SealedRequest(req, body, req.getContentType(), maxFileSize());
    }

    private long maxFileSize() {
        MultipartProperties p = multipart.getIfAvailable();
        return p == null || p.getMaxFileSize() == null ? 1024L * 1024 : p.getMaxFileSize().toBytes();
    }

    private byte[] readCapped(HttpServletRequest req, long limit) throws IOException {
        long declared = req.getContentLengthLong();
        if (declared > limit) throw new SecException(SecCode.SEC_BODY_TOO_LARGE);
        byte[] body = req.getInputStream().readNBytes((int) Math.min(limit + 1, Integer.MAX_VALUE - 8));
        if (body.length > limit) throw new SecException(SecCode.SEC_BODY_TOO_LARGE);
        return body;
    }

    // ---------------------------------------------------------------- idempotency (spec 11)

    private void beginIdempotency(HttpServletRequest req, Ctx c, byte[] plain, Function<String, List<String>> headers) {
        c.idemKey = null;
        if (!c.entry.idem()) return;
        List<String> values = headers.apply(QmSecHeaders.IDEMPOTENCY_KEY);
        if (values == null || values.isEmpty()) return;
        if (values.size() != 1 || !QmSec.isUuidV4(values.get(0))) throw new SecException(SecCode.IDEMPOTENCY_KEY_INVALID);
        UUID key = UUID.fromString(values.get(0));
        IdempotencyStore.Decision d = idempotency.begin(c.userId, key, c.method, c.path, c.query, QmSecCrypto.sha256(plain));
        switch (d.kind()) {
            case REUSED -> throw new SecException(SecCode.IDEMPOTENCY_KEY_REUSED);
            case IN_PROGRESS -> throw new SecException(SecCode.IDEMPOTENCY_IN_PROGRESS, null, 1);
            case TOOK_OVER -> {
                c.idemKey = key;
                audit.record(SecurityAuditLog.Entry.of(AUDIT_IDEM_TAKEOVER).user(c.userId).evidence(null, c.ckidEcho).detail(c.method + " " + c.entry.p()));
            }
            case REPLAY -> c.pendingReplay = d;
            default -> c.idemKey = key;
        }
    }

    // ================================================================ response side (spec 7.1)

    private void forwardSealed(HttpServletRequest original, HttpServletResponse res, FilterChain chain, Ctx c, HttpServletRequest forward) throws ServletException, IOException {
        if (c.pendingReplay != null) {                                   // a stored outcome: no business call, re-sealed fresh for this request
            IdempotencyStore.Decision d = c.pendingReplay;
            Answer a = new Answer();
            a.status = d.status();
            a.contentType = d.body() == null || d.body().length == 0 ? null : d.contentType();
            a.body = d.body() == null ? new byte[0] : d.body();
            a.extra.put(QmSecHeaders.IDEMPOTENT_REPLAYED, "true");
            write(res, c, a);
            return;
        }
        if (PolicyTable.NONE.equals(c.entry.res()) && c.idemKey == null) {
            chain.doFilter(forward, res);                                // downloads and streams are not sealed (spec 4.6)
            return;
        }
        BufferedResponse buffered = new BufferedResponse(res);
        try {
            chain.doFilter(forward, buffered);
        } catch (IOException | ServletException | RuntimeException e) {
            if (c.idemKey != null) idempotency.release(c.userId, c.idemKey);
            throw e;
        }
        Answer a = new Answer();
        a.status = buffered.getStatus();
        a.body = buffered.body();
        a.contentType = a.body.length == 0 ? null : buffered.innerContentType() == null ? "application/octet-stream" : buffered.innerContentType();
        if (c.idemKey != null) {
            if (a.status >= 500) idempotency.release(c.userId, c.idemKey);
            else idempotency.complete(c.userId, c.idemKey, a.status, a.contentType, a.body);
        }
        if (isDeferred(c) && res.getHeader(QmSecHeaders.VERSION) != null) {   // the controller already sealed its own answer
            Answer same = a;
            writePlain(res, same);
            return;
        }
        write(res, c, a);
    }

    private void write(HttpServletResponse res, Ctx c, Answer a) throws IOException {
        if (!c.sealResponses) {                                          // report-only, no envelope: the answer stays as the controller made it
            writePlain(res, a);
            return;
        }
        boolean noBody = a.status == 204 || a.status == 304 || a.body.length == 0;
        boolean encrypt = PolicyTable.ES.equals(c.entry.res()) && c.cekPub != null && !noBody;
        String type = a.body.length == 0 ? null : printable(a.contentType);
        ResponseSealer.Context ctx = new ResponseSealer.Context(c.method, c.path, c.query, c.ckidEcho, c.ridEcho, encrypt ? c.cekid : null, encrypt ? c.cekPub : null);
        ResponseSealer.Sealed s = sealer.seal(ctx, a.status, type, a.body);
        res.setStatus(s.status());
        s.headers().forEach(res::setHeader);
        a.extra.forEach(res::setHeader);
        if (c.rotateDue) res.setHeader(QmSecHeaders.ROTATE, "due");
        if (res.getHeader("Cache-Control") == null) res.setHeader("Cache-Control", "no-store");
        if (s.httpContentType() != null && s.body().length > 0) res.setContentType(s.httpContentType());
        if (!c.head && s.body().length > 0) {
            res.setContentLength(s.body().length);
            res.getOutputStream().write(s.body());
        }
    }

    private void writePlain(HttpServletResponse res, Answer a) throws IOException {
        res.setStatus(a.status);
        a.extra.forEach(res::setHeader);
        if (a.body.length > 0) {
            if (a.contentType != null) res.setContentType(a.contentType);
            res.setContentLength(a.body.length);
            res.getOutputStream().write(a.body);
        }
    }

    /** The inner content type must be printable ASCII and at most 200 characters (spec 4.3); anything else is reduced to the bare media type. */
    private static String printable(String type) {
        if (type == null) return "application/octet-stream";
        boolean ok = type.length() <= 200 && type.chars().allMatch(ch -> ch >= 0x20 && ch <= 0x7E);
        if (ok) return type;
        String bare = type.split(";")[0].trim();
        return bare.isEmpty() || bare.length() > 200 || !bare.chars().allMatch(ch -> ch >= 0x20 && ch <= 0x7E) ? "application/octet-stream" : bare;
    }

    // ================================================================ failures

    /** A step that report-only only logs; in enforce it refuses. */
    private void soft(Ctx c, SecException e) {
        if (c.enforce) throw e;
        logOnly(c, e);
    }

    private void logOnly(Ctx c, SecException e) {
        alerts.failure(e.secCode(), c.group(), false, false, c.userId, c.ckidEcho, c.method, c.entry == null ? null : c.entry.p(), c.ridEcho);
    }

    private void refuse(HttpServletResponse res, Ctx c, SecException e) throws IOException {
        SecCode code = e.secCode();
        alerts.failure(code, c.group(), c.enforce, true, c.userId, c.ckidEcho, c.method, c.entry == null ? null : c.entry.p(), c.ridEcho);
        if (code == SecCode.SEC_SIGNATURE_INVALID || code == SecCode.SEC_REPLAY || code == SecCode.SEC_DECRYPT_FAILED || code == SecCode.SEC_ENVELOPE_INVALID) guard.refused(c.userId);
        Answer a = new Answer();
        a.status = e.status().value();
        a.body = mapper.writeValueAsBytes(ApiError.withData(e.code(), e.getMessage(), e.data()));
        a.contentType = QmSec.JSON_TYPE;
        if (e.retryAfterSeconds() > 0) a.extra.put("Retry-After", Integer.toString(e.retryAfterSeconds()));
        if (code == SecCode.SEC_KEY_ROTATE) a.extra.put("Upgrade", QmSec.VERSION);
        // the answer is signed sign-only (the client key may be the problem), except the idempotency codes, which follow the route (spec 13: "as route")
        boolean asRoute = code.name().startsWith("IDEMPOTENCY_");
        boolean wasSealing = c.sealResponses;
        c.sealResponses = true;
        if (!asRoute) c.cekPub = null;
        try {
            write(res, c, a);
        } finally {
            c.sealResponses = wasSealing;
        }
    }

    private void writeUnsigned(HttpServletResponse res, SecException e) throws IOException {
        res.setStatus(e.status().value());
        res.setContentType(QmSec.JSON_TYPE);
        res.setHeader("Cache-Control", "no-store");
        res.getOutputStream().write(mapper.writeValueAsBytes(ApiError.withData(e.code(), e.getMessage(), e.data())));
    }

    private void writeUnavailable(HttpServletResponse res) throws IOException {
        res.setStatus(HttpStatus.SERVICE_UNAVAILABLE.value());
        res.setContentType(QmSec.JSON_TYPE);
        res.setHeader("Retry-After", "5");
        res.getOutputStream().write(mapper.writeValueAsBytes(ApiError.of("SERVICE_UNAVAILABLE", "The service is temporarily unavailable. Please try again.")));
    }

    private void auditEvidence(Ctx c, CanonicalString canonical) {
        try {
            audit.record(SecurityAuditLog.Entry.of(AUDIT_SEALED_CALL).user(c.userId).evidence(QmSecCrypto.sha256B64(canonical.bytes()), c.env.ckid())
                    .detail(c.method + " " + c.entry.p()));
        } catch (RuntimeException e) {
            log.warn("QMSEC audit of a sealed call failed: {}", e.getClass().getSimpleName());
        }
    }

    /** The first value of a header when it is a single, syntactically valid value; else null (the response then carries "-"). */
    private static String echo(HttpServletRequest req, String name, Function<String, java.util.regex.Matcher> pattern) {
        List<String> v = Collections.list(req.getHeaders(name));
        return v.size() == 1 && v.get(0) != null && pattern.apply(v.get(0)).matches() ? v.get(0) : null;
    }
}
