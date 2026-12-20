package com.project.quizmasterbackend.apisec;

import org.springframework.stereotype.Service;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Builds the key set of {@code GET /api/security/keys} (spec 8.1): protocols, the switch, the server time, the effective modes, the report-only end
 * date, the public server keys and the route policy. Only public keys leave the server. While the switch is off the answer is
 * {@code enabled:false} with no keys (and is not signed: there is no key to sign with).
 */
@Service
public class KeySetService {

    /** The JSON of the key set; field order follows the spec example. */
    public record KeySet(List<String> protocols, boolean enabled, long serverTime, Map<String, String> modes, String reportOnlyUntil,
                         boolean autosaveSignOnly, List<ServerKeyInfo> keys, List<Map<String, Object>> policy) {
    }

    private final QmSecProperties config;
    private final SecuritySettings settings;
    private final ServerKeyProvider keys;
    private final Clock clock;

    public KeySetService(QmSecProperties config, SecuritySettings settings, ServerKeyProvider keys, Clock clock) {
        this.config = config;
        this.settings = settings;
        this.keys = keys;
        this.clock = clock;
    }

    public boolean enabled() {
        return config.enabled() && keys.available();
    }

    public KeySet build() {
        long now = clock.millis();
        if (!enabled()) {
            Map<String, String> modes = new LinkedHashMap<>();
            modes.put("group1", config.mode().group1());
            modes.put("group2", config.mode().group2());
            return new KeySet(List.of(QmSec.VERSION), false, now, modes, null, false, List.of(), List.of());
        }
        SecuritySettings.Effective eff = settings.effective();
        Map<String, String> modes = new LinkedHashMap<>();
        modes.put("group1", eff.modeGroup1());
        modes.put("group2", eff.modeGroup2());
        // The policy table of spec 12.4 (Phase 16.4), with the effective autosave switch applied. It is only published while the switch is on.
        return new KeySet(List.of(QmSec.VERSION), true, now, modes, config.reportOnlyUntil().isBlank() ? null : config.reportOnlyUntil().trim(),
                eff.autosaveSignOnly(), keys.publicKeys(), PolicyTable.json(eff.autosaveSignOnly()));
    }
}
