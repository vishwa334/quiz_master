package com.project.quizmasterbackend;

import com.project.quizmasterbackend.configurations.AdminBootstrap;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class QuizMasterBackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(QuizMasterBackendApplication.class, args);
	}

	/** Roles are seeded by Flyway (V1). This only creates the first admin when ADMIN_USERNAME/ADMIN_PASSWORD are set. */
	@Bean
	public ApplicationRunner adminBootstrapRunner(AdminBootstrap adminBootstrap) {
		return args -> adminBootstrap.run();
	}
}
