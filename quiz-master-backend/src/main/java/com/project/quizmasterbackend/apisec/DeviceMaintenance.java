package com.project.quizmasterbackend.apisec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;

/** Every minute: expire device key sets whose time is up and remove old challenges and nonces (spec 9.6, 10.3). A no-op while the switch is off. */
@Component
public class DeviceMaintenance {

    private static final Logger log = LoggerFactory.getLogger(DeviceMaintenance.class);

    private final DeviceService devices;
    private final Clock clock;

    public DeviceMaintenance(DeviceService devices, Clock apiSecurityClock) {
        this.devices = devices;
        this.clock = apiSecurityClock;
    }

    @Scheduled(fixedDelay = 60_000, initialDelay = 60_000)
    public void run() {
        if (!devices.enabled()) return;
        try {
            devices.maintain(clock.instant());
        } catch (RuntimeException e) {
            log.warn("QMSEC device maintenance failed: {}", e.getClass().getSimpleName());
        }
    }
}
