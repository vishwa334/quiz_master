package com.project.quizmasterbackend;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

/** Needs a running MySQL and env vars (DB_*, JWT_SECRET). Excluded from the default unit-test run. */
@Tag("integration")
@SpringBootTest
class QuizMasterBackendApplicationTests {

	@Test
	void contextLoads() {
	}

}
