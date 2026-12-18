package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EmailResultRecorderTest {

    @Test
    void storedErrorsAreTruncatedSingleLineAndScrubbed() {
        String raw = "failed: Authorization: Bearer SG.abcDEF123 and api_key=SECRET123\nsecond line " + "x".repeat(900);
        String safe = EmailResultRecorder.safeError(raw);
        assertThat(safe).hasSizeLessThanOrEqualTo(EmailResultRecorder.MAX_ERROR);
        assertThat(safe).doesNotContain("SG.abcDEF123").doesNotContain("SECRET123").doesNotContain("\n");
        assertThat(EmailResultRecorder.safeError(null)).isEqualTo("Unknown error");
    }
}
