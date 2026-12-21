package com.project.quizmasterbackend;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/**
 * Needs the local PostgreSQL and env vars (DB_*, JWT_SECRET). Excluded from the default unit-test run.
 * Uses the isolated schema "it_test" like the other integration tests, so running it never migrates the dev schema.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username="
})
class QuizMasterBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
