package com.project.quizmasterbackend.apisec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;

/**
 * Wires the API security layer (Phase 16). With {@code security.api.enabled=false} (the default) no key is read, nothing is validated and no
 * request is touched; the beans below are inert. With it on, the key folder and the settings are validated at start-up and the application does
 * not start if anything is missing or wrong.
 */
@Configuration
@EnableConfigurationProperties(QmSecProperties.class)
public class ApiSecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(ApiSecurityConfig.class);

    @Bean
    public Clock apiSecurityClock() {
        return Clock.systemUTC();
    }

    @Bean
    public ServerKeyProvider serverKeyProvider(QmSecProperties properties, Clock apiSecurityClock) {
        if (!properties.enabled()) return ServerKeyProvider.disabled();
        properties.validate(LocalDate.now(apiSecurityClock));
        if (properties.allowTestKeys()) log.warn("QMSEC security.api.allow-test-keys is on: the published TEST ONLY keys are accepted. This is for automated tests only");
        return ServerKeyLoader.load(properties.keyDir().isBlank() ? null : Path.of(properties.keyDir()), properties.allowTestKeys(), apiSecurityClock);
    }

    @Bean
    public ResponseSealer responseSealer(ServerKeyProvider keys, Clock apiSecurityClock) {
        return new ResponseSealer(keys, apiSecurityClock::millis);
    }

    /**
     * The filter is added to the security chain by SecurityConfig; this stops Spring Boot from also registering it as a plain servlet filter.
     * Exists only while {@code security.api.enabled=true}, like the filter itself.
     */
    @Bean
    @ConditionalOnProperty(prefix = "security.api", name = "enabled", havingValue = "true")
    public FilterRegistrationBean<ApiSecurityFilter> apiSecurityFilterRegistration(org.springframework.beans.factory.ObjectProvider<ApiSecurityFilter> filter) {
        ApiSecurityFilter instance = filter.getIfAvailable();
        FilterRegistrationBean<ApiSecurityFilter> registration = instance == null ? new FilterRegistrationBean<>() : new FilterRegistrationBean<>(instance);
        registration.setEnabled(false);
        return registration;
    }
}
