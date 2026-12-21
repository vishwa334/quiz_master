package com.project.quizmasterbackend.apisec;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

/**
 * The person's own device keys (spec 9.1): challenge, registration, activation, rotation, list and revoke. Every call needs a sign-in; the list and
 * the revoke need nothing more (D11: a person with ten lost devices must still be able to free a slot). Activation and rotation carry a seal that
 * {@link SealedCallVerifier} checks. While {@code security.api.enabled} is false every call answers 400 SEC_NOT_ENABLED and does nothing else.
 */
@RestController
@RequestMapping("/api/security/devices")
@PreAuthorize("isAuthenticated()")
public class DeviceController {

    /** Body of the challenge request. */
    public record ChallengeRequest(String purpose) {
    }

    private record ActivateBody(String encProof) {
    }

    private final DeviceService devices;
    private final SealedCallVerifier verifier;
    private final ResponseSealer sealer;
    private final TenantLookup lookup;
    private final ObjectMapper mapper;

    public DeviceController(DeviceService devices, SealedCallVerifier verifier, ResponseSealer sealer, TenantLookup lookup, ObjectMapper mapper) {
        this.devices = devices;
        this.verifier = verifier;
        this.sealer = sealer;
        this.lookup = lookup;
        this.mapper = mapper;
    }

    @PostMapping("/challenges")
    public ResponseEntity<DeviceService.Challenge> challenge(@RequestBody(required = false) ChallengeRequest request) {
        devices.requireEnabled();
        DeviceService.Challenge c = devices.createChallenge(lookup.context().userId(), request == null ? null : request.purpose());
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(c);
    }

    @PostMapping
    public ResponseEntity<DeviceService.Registered> register(@RequestBody(required = false) DeviceService.Registration request) {
        devices.requireEnabled();
        DeviceService.Registered r = devices.register(lookup.context().userId(), request);
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore()).body(r);
    }

    /** Sealed by the new (PENDING) signing key; the answer is sealed by the server (SIGN / SIGN). */
    @PostMapping("/{deviceId}/activate")
    public ResponseEntity<byte[]> activate(@PathVariable String deviceId, @RequestBody(required = false) byte[] body, HttpServletRequest http) throws IOException {
        devices.requireEnabled();
        long userId = lookup.context().userId();
        UUID id = requireDevice(deviceId);
        byte[] raw = body == null ? new byte[0] : body;
        SealedCallVerifier.Verified v = verifier.verify(http, raw, userId, id, "PENDING");
        String proof;
        try {
            proof = mapper.readValue(raw, ActivateBody.class).encProof();
        } catch (IOException e) {
            throw new SecException(SecCode.SEC_ACTIVATION_INVALID);
        }
        Map<String, Object> device = devices.activate(userId, id, v.ckid(), proof);
        return sealed(http, v, HttpStatus.OK, device);
    }

    /** Sealed by the device's current ACTIVE signing key; registers the next key set as PENDING (the answer is as for a registration). */
    @PostMapping("/{deviceId}/rotate")
    public ResponseEntity<byte[]> rotate(@PathVariable String deviceId, @RequestBody(required = false) byte[] body, HttpServletRequest http) throws IOException {
        devices.requireEnabled();
        long userId = lookup.context().userId();
        UUID id = requireDevice(deviceId);
        byte[] raw = body == null ? new byte[0] : body;
        SealedCallVerifier.Verified v = verifier.verify(http, raw, userId, id, "ACTIVE");
        DeviceService.Registration registration;
        try {
            registration = mapper.readValue(raw, DeviceService.Registration.class);
        } catch (IOException e) {
            throw new SecException(SecCode.SEC_REGISTRATION_INVALID);
        }
        return sealed(http, v, HttpStatus.CREATED, devices.rotate(userId, id, registration));
    }

    @GetMapping
    public ResponseEntity<DeviceService.Page> list(@RequestParam(required = false) String status, @RequestParam(required = false) String cursor,
                                                   @RequestParam(required = false) Integer limit) {
        devices.requireEnabled();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(devices.listOwn(lookup.context().userId(), status, cursor, limit));
    }

    /** {@code reason=logout} marks the revoke as a sign-out (spec 9.4: revokedBy LOGOUT); anything else is the owner's own decision (USER). */
    @DeleteMapping("/{deviceId}")
    public ResponseEntity<Void> revoke(@PathVariable String deviceId, @RequestParam(required = false) String reason) {
        devices.requireEnabled();
        devices.revokeOwn(lookup.context().userId(), deviceId, "logout".equalsIgnoreCase(reason));
        return ResponseEntity.noContent().build();
    }

    private UUID requireDevice(String text) {
        UUID id = DeviceService.parse(text);
        if (id == null) throw new NotFoundException("Device", text);
        return id;
    }

    /** The server's seal on the answer: sign-only, the echoes of the request's ckid and rid. */
    private ResponseEntity<byte[]> sealed(HttpServletRequest http, SealedCallVerifier.Verified v, HttpStatus status, Object body) throws IOException {
        byte[] json = mapper.writeValueAsBytes(body);
        ResponseSealer.Context ctx = new ResponseSealer.Context(Canonicalizer.method(http.getMethod()), Canonicalizer.path(http.getRequestURI()),
                Canonicalizer.query(http.getQueryString()), v.ckid(), v.rid(), null, null);
        ResponseSealer.Sealed s = sealer.seal(ctx, status.value(), QmSec.JSON_TYPE, json);
        HttpHeaders headers = new HttpHeaders();
        s.headers().forEach(headers::set);
        return ResponseEntity.status(status).contentType(MediaType.APPLICATION_JSON).cacheControl(CacheControl.noStore()).headers(headers).body(s.body());
    }
}
