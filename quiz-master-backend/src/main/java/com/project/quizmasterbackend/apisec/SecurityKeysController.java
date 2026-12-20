package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

/**
 * Public key discovery of qm-sec/1 (spec 8.1). Both endpoints are public by design (the client needs them before it can sign anything) and expose
 * public information only: server public keys, the switch and the time. {@code /keys} is rate limited per address. While the switch is off it
 * answers {@code enabled:false} and nothing else.
 */
@RestController
@RequestMapping("/api/security")
public class SecurityKeysController {

    static final int KEYS_PER_MINUTE = 120;

    private final KeySetService keySet;
    private final ResponseSealer sealer;
    private final ObjectMapper mapper;
    private final PublicRateLimiter limiter;
    private final Clock clock;

    public SecurityKeysController(KeySetService keySet, ResponseSealer sealer, ObjectMapper mapper, PublicRateLimiter limiter, Clock apiSecurityClock) {
        this.keySet = keySet;
        this.sealer = sealer;
        this.mapper = mapper;
        this.limiter = limiter;
        this.clock = apiSecurityClock;
    }

    /**
     * Sign-only answer (QM-Sec-Ckid and QM-Sec-Cekid are "-"); the client sends QM-Sec-Rid so the echo binds the answer to its call.
     * Method, path and query of the signature are those of this very request.
     */
    @GetMapping("/keys")
    public ResponseEntity<byte[]> keys(HttpServletRequest request) throws JsonProcessingException {
        limiter.check("qmsec-keys:" + request.getRemoteAddr(), KEYS_PER_MINUTE, Duration.ofMinutes(1));
        byte[] json = mapper.writeValueAsBytes(keySet.build());
        ResponseEntity.BodyBuilder ok = ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).cacheControl(CacheControl.noStore());
        if (!keySet.enabled()) return ok.body(json);
        ResponseSealer.Context ctx = new ResponseSealer.Context("GET", Canonicalizer.path(request.getRequestURI()), Canonicalizer.query(request.getQueryString()),
                null, echoRid(request), null, null);
        ResponseSealer.Sealed sealed = sealer.seal(ctx, HttpStatus.OK.value(), QmSec.JSON_TYPE, json);
        HttpHeaders headers = new HttpHeaders();
        sealed.headers().forEach(headers::set);
        return ok.headers(headers).body(sealed.body());
    }

    /** Plain server time for the clock offset before a key set is loaded. */
    @GetMapping("/time")
    public Map<String, Long> time() {
        return Map.of("serverTime", clock.millis());
    }

    /** The request's QM-Sec-Rid when it is a single valid UUID v4, else null (the response then carries "-"). */
    private static String echoRid(HttpServletRequest request) {
        var values = java.util.Collections.list(request.getHeaders(QmSecHeaders.RID));
        return values.size() == 1 && QmSec.isUuidV4(values.get(0)) ? values.get(0) : null;
    }
}
