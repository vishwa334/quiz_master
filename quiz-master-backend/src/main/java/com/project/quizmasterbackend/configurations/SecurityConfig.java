package com.project.quizmasterbackend.configurations;

import com.project.quizmasterbackend.services.implementation.UserDetailsServiceImpl;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.ProviderManager;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.project.quizmasterbackend.apisec.ApiSecurityFilter;
import com.project.quizmasterbackend.apisec.QmSecHeaders;
import org.springframework.beans.factory.ObjectProvider;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(UserDetailsServiceImpl userDetailsService, PasswordEncoder passwordEncoder) {
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider();
        provider.setUserDetailsService(userDetailsService);
        provider.setPasswordEncoder(passwordEncoder);
        return new ProviderManager(provider);
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtRequestFilter jwtRequestFilter,
                                                   ApiErrorWriter errors, ObjectProvider<ApiSecurityFilter> apiSecurityFilter) throws Exception {
        http.cors(c -> {})
            .csrf(c -> c.disable()) // stateless bearer tokens, no cookies
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            // Phase 14b (SEC-13): the API never serves a page, so nothing may load or frame its responses; the few HTML pages the server renders for crawlers
            // set their own, looser policy (see PublicSeoController). Nosniff, frame denial and no-cache come from Spring Security's defaults.
            .headers(h -> h
                .contentSecurityPolicy(c -> c.policyDirectives("default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'"))
                .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN))
                .httpStrictTransportSecurity(t -> t.includeSubDomains(true).maxAgeInSeconds(31536000))
                .permissionsPolicy(p -> { p.policy("camera=(), microphone=(), geolocation=(), payment=(), usb=()"); }))
            .exceptionHandling(e -> e
                .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                .accessDeniedHandler((req, res, ex) -> errors.write(res, HttpStatus.FORBIDDEN, "FORBIDDEN", "Access denied")))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/register", "/api/login", "/error").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/public/college-applications").permitAll()
                // Phase 10: forgotten password, reset and email verification links (public, rate limited in the service) and the public contact form.
                .requestMatchers(HttpMethod.POST, "/api/auth/forgot-password", "/api/auth/reset-password", "/api/auth/verify-email").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/public/contact").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/contact/status").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/site-content/*", "/api/public/media/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/creators/*").permitAll()
                // Phase 9: anyone may check a verification code printed on a result card or certificate (rate limited in the controller).
                .requestMatchers(HttpMethod.GET, "/api/public/verify/*").permitAll()
                // Phase 7: public quizzes (landing page, explore list, home rows) and the pages crawlers and link previews fetch.
                .requestMatchers(HttpMethod.GET, "/api/public/quizzes", "/api/public/quizzes/*", "/api/public/home/quizzes", "/api/categories/tree").permitAll()
                .requestMatchers(HttpMethod.GET, "/quiz/*", "/creator/*", "/explore", "/sitemap.xml", "/robots.txt").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/quiz/*", "/creator/*", "/explore", "/sitemap.xml", "/robots.txt").permitAll()
                // Phase 16.2: key discovery of the API security layer (public keys, the switch and the server time only; the client needs them before it can sign).
                .requestMatchers(HttpMethod.GET, "/api/security/keys", "/api/security/time").permitAll()
                // Phase 16.4: device keys of the API security layer need a sign-in (the admin view is under /api/admin/** below); each call answers SEC_NOT_ENABLED while the layer is off.
                .requestMatchers("/api/security/devices", "/api/security/devices/**").authenticated()
                // Phase 11: payments. The gateway's webhook is public (verified by its signature); the DEMO/STRIPE badge is public; buying and reading payments need a login.
                .requestMatchers(HttpMethod.POST, "/api/payments/stripe/webhook").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/payments/config").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/quizzes/*/checkout").authenticated()
                .requestMatchers("/api/payments/**").authenticated()
                // Phase 12: learning content. Public lists, home rows and one item by its link need no login (visibility is checked in the service: what the
                // reader may not see is a 404); a note's file is open to visitors for public notes; the feed needs a login; the studio is for people who may author.
                .requestMatchers(HttpMethod.GET, "/api/public/learning", "/api/public/learning/home", "/api/public/learning/*/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/learning/items/*/download", "/api/learning/items/*/cover").permitAll()
                .requestMatchers(HttpMethod.GET, "/learn", "/learn/*", "/learn/*/*").permitAll()
                .requestMatchers(HttpMethod.HEAD, "/learn", "/learn/*", "/learn/*/*").permitAll()
                .requestMatchers("/api/learning/feed").authenticated()
                .requestMatchers("/api/learning/items", "/api/learning/items/**").hasAnyAuthority("ADMIN", "ORG_COLLEGE_ADMIN", "ORG_TEACHER", "ORG_CREATOR")
                // Phase 3: identity, organisations. Finer rules are @PreAuthorize on the controllers.
                .requestMatchers("/api/me/memberships").hasAuthority("USER")
                .requestMatchers("/api/me", "/api/me/**", "/api/auth/switch-organisation").authenticated()
                // Phase 5: individual creators. /api/creators/* helpers and /api/me/creator need only a login; /api/creator/** needs the CREATOR role of the token's workspace.
                .requestMatchers("/api/creators/**").authenticated()
                .requestMatchers("/api/creator/**").hasAuthority("ORG_CREATOR")
                // Phase 13: dashboards, reports and my exports need a login; the services decide what each role may see (scope comes from the token and the database).
                .requestMatchers("/api/dashboards", "/api/dashboards/**", "/api/reports", "/api/reports/**", "/api/exports", "/api/exports/**").authenticated()
                .requestMatchers("/api/admin/**").hasAuthority("ADMIN")
                // Phase 6: quizzes and the question bank are managed by college staff, creators and the platform admin (never students).
                .requestMatchers("/api/org/quizzes/**", "/api/org/questions/**").hasAnyAuthority("ADMIN", "ORG_COLLEGE_ADMIN", "ORG_TEACHER", "ORG_CREATOR")
                // Phase 8: the exam engine. Attempts: any signed-in person on their own (ownership is checked per attempt); staff views of attempts.
                .requestMatchers("/api/attempts", "/api/attempts/**").authenticated()
                .requestMatchers("/api/org/attempts/**").hasAnyAuthority("ADMIN", "ORG_COLLEGE_ADMIN", "ORG_TEACHER", "ORG_CREATOR")
                // Phase 9: results. Certificates (own PDF, staff scope) need a login; staff reports and certificate actions are for staff; the grade scale for whoever runs the organisation.
                .requestMatchers("/api/certificates/**").authenticated()
                .requestMatchers("/api/org/certificates/**", "/api/org/students/**").hasAnyAuthority("ADMIN", "ORG_COLLEGE_ADMIN", "ORG_TEACHER", "ORG_CREATOR")
                .requestMatchers("/api/org/grade-scale").hasAnyAuthority("ADMIN", "ORG_COLLEGE_ADMIN", "ORG_CREATOR")
                .requestMatchers("/api/categories/tree").authenticated()
                // Phase 14b: the college admin's own writes are refused here, before the request body is read, so a teacher or student gets the same 403
                // whatever they send (without these lines a malformed body would answer 400 with the field names). The controllers keep their @PreAuthorize.
                .requestMatchers(HttpMethod.PUT, "/api/org/profile").hasAuthority("ORG_COLLEGE_ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/org/departments", "/api/org/departments/**", "/api/org/members", "/api/org/members/**").hasAuthority("ORG_COLLEGE_ADMIN")
                .requestMatchers(HttpMethod.PUT, "/api/org/departments/**", "/api/org/members/**").hasAuthority("ORG_COLLEGE_ADMIN")
                .requestMatchers(HttpMethod.DELETE, "/api/org/departments/**", "/api/org/members/**").hasAuthority("ORG_COLLEGE_ADMIN")
                .requestMatchers("/api/org/**").hasAnyAuthority("ORG_COLLEGE_ADMIN", "ORG_TEACHER", "ORG_STUDENT")
                .requestMatchers(HttpMethod.GET, "/api/category/**", "/api/quiz/**", "/api/question/**").hasAnyAuthority("USER", "ADMIN")
                .requestMatchers("/api/category/**", "/api/quiz/**", "/api/question/**").hasAuthority("ADMIN")
                .requestMatchers(HttpMethod.POST, "/api/quizResult/**").hasAuthority("USER")
                .requestMatchers(HttpMethod.GET, "/api/quizResult/all/**").hasAuthority("ADMIN")
                .requestMatchers(HttpMethod.GET, "/api/quizResult/**").hasAnyAuthority("USER", "ADMIN")
                .anyRequest().denyAll())
            .addFilterBefore(jwtRequestFilter, UsernamePasswordAuthenticationFilter.class)
            .addFilterAfter(new PasswordChangeRequiredFilter(errors), JwtRequestFilter.class);
        // Phase 16.6: the seal-and-lock filter runs after sign-in and the password-change check, before authorisation. The bean exists only while
        // security.api.enabled=true, so with the switch off (the default) the chain is exactly what it was.
        apiSecurityFilter.ifAvailable(f -> http.addFilterAfter(f, PasswordChangeRequiredFilter.class));
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${app.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(Arrays.stream(allowedOrigins.split(",")).map(String::trim).filter(o -> !o.isEmpty()).collect(Collectors.toList()));
        config.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        // Phase 16.2 (protocol spec 4.7): the qm-sec/1 headers are allowed and exposed; custom headers make cross-origin calls pre-flighted (cached for 10 minutes).
        List<String> allowedHeaders = new ArrayList<>(Arrays.asList("Authorization", "Content-Type"));
        allowedHeaders.addAll(QmSecHeaders.CORS_ALLOWED);
        config.setAllowedHeaders(allowedHeaders);
        List<String> exposedHeaders = new ArrayList<>(Arrays.asList("X-Auth-Token"));
        exposedHeaders.addAll(QmSecHeaders.CORS_EXPOSED);
        config.setExposedHeaders(exposedHeaders);
        config.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }
}
