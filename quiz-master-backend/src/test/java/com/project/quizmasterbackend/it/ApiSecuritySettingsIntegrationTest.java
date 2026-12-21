package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 16.2, admin settings of the API security layer on the real schema (server switch off, the default): defaults, validation ranges, and the rule
 * that settings may only tighten (TM-4): a value weaker than the server configuration is refused with 422 SEC_SETTING_WEAKER and an audit row that
 * stays although the change is rolled back.
 */
class ApiSecuritySettingsIntegrationTest extends LearningTestBase {

    static final String URL = "/api/admin/platform-settings";

    @BeforeAll
    @AfterAll
    void removeSecuritySettings() {
        jdbc.update("delete from platform_setting where setting_key like 'security.%'");
    }

    @AfterEach
    void resetBetweenTests() {
        removeSecuritySettings();
    }

    int audits(String event) {
        return count("select count(*) from security_audit_log where event = ?", event);
    }

    @Test
    void defaultsAreTheSpecDefaultsAndAreVisibleToTheAdminOnly() throws Exception {
        get(null, URL, 401);
        get(registerUser().token(), URL, 403);
        put(registerUser().token(), URL, Map.of("securityDeviceLimit", 5), 403);
        JsonNode v = get(adminToken, URL, 200);
        assertThat(v.get("securityModeGroup1").asText()).isEqualTo("config");
        assertThat(v.get("securityModeGroup2").asText()).isEqualTo("config");
        assertThat(v.get("securityAutosaveSignOnly").asText()).isEqualTo("config");
        assertThat(v.get("securityDeviceLimit").asInt()).isEqualTo(10);
        assertThat(v.get("securityClientKeyLifetimeDays").asInt()).isEqualTo(90);
        assertThat(v.get("securityRetiringGraceHours").asInt()).isEqualTo(24);
        assertThat(v.get("securityApiEnabled").asBoolean()).as("the server switch is off by default").isFalse();
        assertThat(v.get("securityEffectiveModeGroup1").asText()).isEqualTo("enforce");
        assertThat(v.get("securityEffectiveModeGroup2").asText()).isEqualTo("report-only");
    }

    @Test
    void numbersAreValidatedAndNothingIsSavedWhenOneIsWrong() throws Exception {
        for (Map<String, Object> bad : java.util.List.of(Map.<String, Object>of("securityDeviceLimit", 0), Map.<String, Object>of("securityDeviceLimit", 21),
                Map.<String, Object>of("securityClientKeyLifetimeDays", 6), Map.<String, Object>of("securityClientKeyLifetimeDays", 91),
                Map.<String, Object>of("securityRetiringGraceHours", 0), Map.<String, Object>of("securityRetiringGraceHours", 25),
                Map.<String, Object>of("securityModeGroup2", "audit-only"), Map.<String, Object>of("securityAutosaveSignOnly", "maybe"))) {
            assertThat(code(put(adminToken, URL, bad, 400))).as(bad.toString()).isEqualTo("VALIDATION_FAILED");
        }
        // one wrong value rejects the whole request, also the good ones in it
        Map<String, Object> mixed = new HashMap<>();
        mixed.put("securityDeviceLimit", 4);
        mixed.put("securityRetiringGraceHours", 99);
        put(adminToken, URL, mixed, 400);
        assertThat(get(adminToken, URL, 200).get("securityDeviceLimit").asInt()).isEqualTo(10);
        assertThat(count("select count(*) from platform_setting where setting_key like 'security.%'")).isZero();
    }

    @Test
    void validChangesAreSavedAuditedAndLeaveOtherSettingsAlone() throws Exception {
        int before = audits("SETTING_CHANGED");
        String sender = get(adminToken, URL, 200).get("senderName").asText();
        Map<String, Object> req = new HashMap<>();
        req.put("securityDeviceLimit", 3);
        req.put("securityClientKeyLifetimeDays", 30);
        req.put("securityRetiringGraceHours", 12);
        req.put("securityModeGroup2", "enforce");                 // stricter than the server configuration (report-only): allowed
        JsonNode v = put(adminToken, URL, req, 200);
        assertThat(v.get("securityDeviceLimit").asInt()).isEqualTo(3);
        assertThat(v.get("securityClientKeyLifetimeDays").asInt()).isEqualTo(30);
        assertThat(v.get("securityRetiringGraceHours").asInt()).isEqualTo(12);
        assertThat(v.get("securityModeGroup2").asText()).isEqualTo("enforce");
        assertThat(v.get("securityEffectiveModeGroup2").asText()).isEqualTo("enforce");
        assertThat(v.get("senderName").asText()).isEqualTo(sender);
        assertThat(audits("SETTING_CHANGED")).as("one audit row per changed value").isEqualTo(before + 4);
        assertThat(get(adminToken, URL, 200)).isEqualTo(v);

        // an unrelated save keeps the security values, and an identical value is not a change
        put(adminToken, URL, Map.of("senderName", "Quiz Master Team"), 200);
        try {
            JsonNode again = put(adminToken, URL, Map.of("securityDeviceLimit", 3), 200);
            assertThat(again.get("securityDeviceLimit").asInt()).isEqualTo(3);
            assertThat(again.get("securityRetiringGraceHours").asInt()).isEqualTo(12);
            assertThat(audits("SETTING_CHANGED")).isEqualTo(before + 4);
        } finally {
            put(adminToken, URL, Map.of("senderName", sender), 200);
        }
        // back to following the server
        JsonNode reset = put(adminToken, URL, Map.of("securityModeGroup2", "config"), 200);
        assertThat(reset.get("securityEffectiveModeGroup2").asText()).isEqualTo("report-only");
    }

    @Test
    void aWeakerModeThanTheServerConfigurationIsRefusedAndAudited() throws Exception {
        int rejected = audits("SETTING_REJECTED_WEAKER");
        JsonNode body = put(adminToken, URL, Map.of("securityModeGroup1", "report-only"), 422);       // the server configuration enforces group 1
        assertThat(code(body)).isEqualTo("SEC_SETTING_WEAKER");
        assertThat(audits("SETTING_REJECTED_WEAKER")).as("the refusal is audited although the change was rolled back").isEqualTo(rejected + 1);
        assertThat(jdbc.queryForObject("select detail from security_audit_log where event = 'SETTING_REJECTED_WEAKER' order by id desc limit 1", String.class))
                .contains("security.mode.group1").contains("report-only").contains("enforce");
        assertThat(jdbc.queryForObject("select actor_user_id from security_audit_log where event = 'SETTING_REJECTED_WEAKER' order by id desc limit 1", Long.class)).isNotNull();
        assertThat(get(adminToken, URL, 200).get("securityModeGroup1").asText()).isEqualTo("config");
        assertThat(get(adminToken, URL, 200).get("securityEffectiveModeGroup1").asText()).isEqualTo("enforce");

        // autosave on the sign-only path can be switched on only where the server configuration already allows it
        assertThat(code(put(adminToken, URL, Map.of("securityAutosaveSignOnly", "true"), 422))).isEqualTo("SEC_SETTING_WEAKER");
        assertThat(audits("SETTING_REJECTED_WEAKER")).isEqualTo(rejected + 2);

        // a weaker value inside a bigger request refuses the whole request: the good values are not saved either
        Map<String, Object> mixed = new HashMap<>();
        mixed.put("securityDeviceLimit", 2);
        mixed.put("securityModeGroup1", "report-only");
        assertThat(code(put(adminToken, URL, mixed, 422))).isEqualTo("SEC_SETTING_WEAKER");
        assertThat(get(adminToken, URL, 200).get("securityDeviceLimit").asInt()).isEqualTo(10);
    }

    @Test
    void enforceThenWeakerAgainIsRefusedAndConfigIsAlwaysAllowedAsTheWayBack() throws Exception {
        put(adminToken, URL, Map.of("securityModeGroup1", "enforce"), 200);                        // equal to the configuration: allowed
        assertThat(code(put(adminToken, URL, Map.of("securityModeGroup1", "report-only"), 422))).isEqualTo("SEC_SETTING_WEAKER");
        JsonNode v = put(adminToken, URL, Map.of("securityModeGroup1", "config"), 200);
        assertThat(v.get("securityModeGroup1").asText()).isEqualTo("config");
        assertThat(v.get("securityEffectiveModeGroup1").asText()).isEqualTo("enforce");
        put(adminToken, URL, Map.of("securityAutosaveSignOnly", "false"), 200);                    // the stricter value is always allowed
        assertThat(get(adminToken, URL, 200).get("securityAutosaveSignOnly").asText()).isEqualTo("false");
    }
}
