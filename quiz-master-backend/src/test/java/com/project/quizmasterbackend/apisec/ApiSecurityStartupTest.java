package com.project.quizmasterbackend.apisec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Fail-fast start-up of the key ring (16.2): with the switch off nothing is read; with it on, a missing or invalid key stops the application with a clear message. */
class ApiSecurityStartupTest {

    final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(ApiSecurityConfig.class);

    static String rootMessage(Throwable t) {
        StringBuilder all = new StringBuilder();
        for (Throwable c = t; c != null; c = c.getCause()) all.append(c.getMessage()).append(" | ");
        return all.toString();
    }

    static String until() {
        return "security.api.report-only-until=" + LocalDate.now().plusDays(10);
    }

    @Test
    void withTheSwitchOffTheApplicationStartsWithoutKeysAndWithoutValidatingAnything() {
        runner.withPropertyValues("security.api.key-cache-ttl-seconds=999", "security.api.key-dir=/does/not/exist").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(ServerKeyProvider.class).available()).isFalse();
            assertThat(ctx.getBean(QmSecProperties.class).enabled()).isFalse();
        });
        runner.run(ctx -> assertThat(ctx).hasNotFailed());
    }

    @Test
    void withTheSwitchOnAMissingKeyFolderStopsTheApplication() {
        runner.withPropertyValues("security.api.enabled=true", until()).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("key ring").contains("SECURITY_API_KEY_DIR");
        });
    }

    @Test
    void withTheSwitchOnAnEmptyKeyFolderOrABadKeyStopsTheApplication(@TempDir Path dir) throws Exception {
        runner.withPropertyValues("security.api.enabled=true", "security.api.key-dir=" + dir, "security.api.allow-test-keys=true", until()).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("no encryption key");
        });
        Files.writeString(dir.resolve("srv-enc-2026-12-01.pem"), "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----\n");
        Files.writeString(dir.resolve("srv-sign-2026-12-01.pem"), QmSecTestSupport.pem("server-sign", "private"));
        runner.withPropertyValues("security.api.enabled=true", "security.api.key-dir=" + dir, "security.api.allow-test-keys=true", until()).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("srv-enc-2026-12-01.pem");
        });
    }

    @Test
    void withTheSwitchOnTheTestKeysAreRefusedUnlessTheTestFlagIsSet(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("srv-enc-2026-12-01.pem"), QmSecTestSupport.pem("server-enc", "private"));
        Files.writeString(dir.resolve("srv-sign-2026-12-01.pem"), QmSecTestSupport.pem("server-sign", "private"));
        runner.withPropertyValues("security.api.enabled=true", "security.api.key-dir=" + dir, until()).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("TEST ONLY");
        });
        runner.withPropertyValues("security.api.enabled=true", "security.api.key-dir=" + dir, "security.api.allow-test-keys=true", until()).run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(ServerKeyProvider.class).available()).isTrue();
            assertThat(ctx.getBean(ResponseSealer.class)).isNotNull();
        });
    }

    @Test
    void withTheSwitchOnBadSettingsStopTheApplicationBeforeAnyKeyIsRead(@TempDir Path dir) throws Exception {
        Files.writeString(dir.resolve("srv-enc-2026-12-01.pem"), QmSecTestSupport.pem("server-enc", "private"));
        Files.writeString(dir.resolve("srv-sign-2026-12-01.pem"), QmSecTestSupport.pem("server-sign", "private"));
        String base1 = "security.api.enabled=true", base2 = "security.api.key-dir=" + dir, base3 = "security.api.allow-test-keys=true";
        runner.withPropertyValues(base1, base2, base3, until(), "security.api.key-cache-ttl-seconds=31").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("key-cache-ttl-seconds");
        });
        runner.withPropertyValues(base1, base2, base3).run(ctx -> {               // group 2 is report-only by default and has no end date
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("report-only-until");
        });
        runner.withPropertyValues(base1, base2, base3, "security.api.report-only-until=" + LocalDate.now().plusDays(31)).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("30 days");
        });
        runner.withPropertyValues(base1, base2, base3, "security.api.mode.group2=enforce").run(ctx -> assertThat(ctx).hasNotFailed());   // nothing report-only: no end date needed
    }

    @Test
    void everyDocumentedEnvironmentVariableBindsToItsProperty() {
        java.util.Map<String, Object> env = new java.util.LinkedHashMap<>();
        env.put("SECURITY_API_ENABLED", "false");
        env.put("SECURITY_API_KEY_DIR", "/keys");
        env.put("SECURITY_API_MODE_GROUP1", "report-only");
        env.put("SECURITY_API_MODE_GROUP2", "enforce");
        env.put("SECURITY_API_REPORT_ONLY_UNTIL", "2027-01-15");
        env.put("SECURITY_API_AUTOSAVE_SIGN_ONLY", "true");
        env.put("SECURITY_API_CLOCK_SKEW_SECONDS", "60");
        env.put("SECURITY_API_KEY_CACHE_TTL_SECONDS", "15");
        env.put("SECURITY_API_MAX_BODY_BYTES", "2048");
        env.put("SECURITY_API_MAX_MULTIPART_BYTES", "4096");
        env.put("SECURITY_API_MIN_VERSION", "qm-sec/1");
        env.put("SECURITY_API_ALLOW_TEST_KEYS", "true");
        runner.withInitializer(ctx -> ctx.getEnvironment().getPropertySources().addFirst(new org.springframework.core.env.SystemEnvironmentPropertySource(org.springframework.core.env.StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, env))).run(ctx -> {
            QmSecProperties p = ctx.getBean(QmSecProperties.class);
            assertThat(p.enabled()).isFalse();
            assertThat(p.keyDir()).isEqualTo("/keys");
            assertThat(p.mode().group1()).isEqualTo("report-only");
            assertThat(p.mode().group2()).isEqualTo("enforce");
            assertThat(p.reportOnlyUntil()).isEqualTo("2027-01-15");
            assertThat(p.autosaveSignOnly()).isTrue();
            assertThat(p.clockSkewSeconds()).isEqualTo(60);
            assertThat(p.keyCacheTtlSeconds()).isEqualTo(15);
            assertThat(p.maxBodyBytes()).isEqualTo(2048);
            assertThat(p.maxMultipartBytes()).isEqualTo(4096);
            assertThat(p.minVersion()).isEqualTo("qm-sec/1");
            assertThat(p.allowTestKeys()).isTrue();
        });
    }
}
