package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.annotation.Scheduled;

import java.io.InputStream;
import java.time.Duration;
import java.util.Properties;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Integration tests run with scheduling off, so guard the scheduler's delay values here (a "30s" default once stopped startup). */
class SchedulingConfigValuesTest {

    private static final Pattern DEFAULT = Pattern.compile("\\$\\{[^:}]+:([^}]+)}");

    @Test
    void dispatchJobDelayDefaultsAreIsoDurations() throws Exception {
        Scheduled s = EmailDispatchJob.class.getMethod("run").getAnnotation(Scheduled.class);
        for (String value : new String[]{s.fixedDelayString(), s.initialDelayString()}) {
            Matcher m = DEFAULT.matcher(value);
            assertTrue(m.find(), "expected a ${key:default} placeholder in " + value);
            assertDoesNotThrow(() -> Duration.parse(m.group(1)));
        }
    }

    @Test
    void applicationPropertiesPollIntervalIsIsoDuration() throws Exception {
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            p.load(in);
        }
        Matcher m = DEFAULT.matcher(p.getProperty("app.mail.poll-interval"));
        assertTrue(m.find());
        assertDoesNotThrow(() -> Duration.parse(m.group(1)));
    }

    @Test
    void examAutoSubmitJobDelayDefaultsAreIsoDurations() throws Exception {
        Scheduled s = com.project.quizmasterbackend.configurations.ExamAutoSubmitJob.class.getMethod("run").getAnnotation(Scheduled.class);
        for (String value : new String[]{s.fixedDelayString(), s.initialDelayString()}) {
            Matcher m = DEFAULT.matcher(value);
            assertTrue(m.find(), "expected a ${key:default} placeholder in " + value);
            assertDoesNotThrow(() -> Duration.parse(m.group(1)));
        }
    }

    @Test
    void applicationPropertiesExamDurationsAreIsoDurations() throws Exception {
        Properties p = new Properties();
        try (InputStream in = getClass().getResourceAsStream("/application.properties")) {
            p.load(in);
        }
        for (String key : new String[]{"app.exam.auto-submit-interval", "app.exam.auto-submit-grace"}) {
            Matcher m = DEFAULT.matcher(p.getProperty(key));
            assertTrue(m.find(), key);
            assertDoesNotThrow(() -> Duration.parse(m.group(1)));
        }
    }
}
