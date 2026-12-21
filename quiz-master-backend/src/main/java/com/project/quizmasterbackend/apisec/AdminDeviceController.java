package com.project.quizmasterbackend.apisec;

import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Platform admin view of device keys (spec 9.1): the devices of any person (or of everybody), and revoking one. Platform admin only. While
 * {@code security.api.enabled} is false both calls answer 400 SEC_NOT_ENABLED and do nothing else.
 */
@RestController
@RequestMapping("/api/admin/security/devices")
@PreAuthorize("hasAuthority('ADMIN')")
public class AdminDeviceController {

    private final DeviceService devices;
    private final TenantLookup lookup;

    public AdminDeviceController(DeviceService devices, TenantLookup lookup) {
        this.devices = devices;
        this.lookup = lookup;
    }

    @GetMapping
    public ResponseEntity<DeviceService.Page> list(@RequestParam(required = false) Long userId, @RequestParam(required = false) String status,
                                                   @RequestParam(required = false) String cursor, @RequestParam(required = false) Integer limit) {
        devices.requireEnabled();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(devices.listAdmin(userId, status, cursor, limit));
    }

    @DeleteMapping("/{deviceId}")
    public ResponseEntity<Void> revoke(@PathVariable String deviceId) {
        devices.requireEnabled();
        devices.revokeAsAdmin(lookup.context().userId(), deviceId);
        return ResponseEntity.noContent().build();
    }
}
