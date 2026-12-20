package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * SEC-15 on the real application: wrong sign-ins are limited per address and account (3 here), new accounts per address (4 here), and the other public
 * forms keep their own limits. This class runs with the limits switched on; every other class runs with them off because they all share one address.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.auth.login-max-failures=3",
        "app.auth.register-max-per-hour=4",
        "app.public.verify-rate-per-minute=3"
})
@AutoConfigureMockMvc
class AuthAbuseIntegrationTest extends PaymentsTestBase {

    @org.junit.jupiter.api.BeforeAll
    @org.junit.jupiter.api.AfterAll
    void clearQueuedMails() {
        jdbc.update("delete from email_outbox where status = 'QUEUED' and created_at > now() - interval '1 hour'");
    }

    MockHttpServletResponse post(String address, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder b = request(HttpMethod.POST, java.net.URI.create(url)).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        b.with(r -> {
            r.setRemoteAddr(address);
            return r;
        });
        return mvc.perform(b).andReturn().getResponse();
    }

    int login(String address, String user, String password) throws Exception {
        return post(address, "/api/login", Map.of("username", user, "password", password)).getStatus();
    }

    @Test
    void wrongPasswordsAreLimitedPerAddressAndAccountAndAGoodSignInClearsTheCount() throws Exception {
        String user = uniq("lg");
        assertThat(post("10.9.0.1", "/api/register", Map.of("firstName", "L", "username", user, "password", PW, "email", user + "@example.test")).getStatus()).isEqualTo(200);

        for (int i = 0; i < 3; i++) assertThat(login("10.9.0.2", user, "wrong-" + i)).isEqualTo(401);
        MockHttpServletResponse locked = post("10.9.0.2", "/api/login", Map.of("username", user, "password", "wrong-again"));
        assertThat(locked.getStatus()).isEqualTo(429);
        assertThat(locked.getContentAsString(StandardCharsets.UTF_8)).contains("RATE_LIMITED").doesNotContain(user);
        // even the right password is held back from that address until the window ends: guessing and then confirming is no faster
        assertThat(login("10.9.0.2", user, PW)).isEqualTo(429);
        // the same person from another address, and another account from that address, are not affected by this pair
        assertThat(login("10.9.0.3", user, PW)).isEqualTo(200);
        String other = uniq("lg");
        assertThat(post("10.9.0.1", "/api/register", Map.of("firstName", "L", "username", other, "password", PW, "email", other + "@example.test")).getStatus()).isEqualTo(200);
        assertThat(login("10.9.0.2", other, PW)).isEqualTo(200);

        // two failures, a good sign-in, two more failures: the good one cleared the count
        String third = uniq("lg");
        post("10.9.0.1", "/api/register", Map.of("firstName", "L", "username", third, "password", PW, "email", third + "@example.test"));
        assertThat(login("10.9.0.4", third, "x1")).isEqualTo(401);
        assertThat(login("10.9.0.4", third, "x2")).isEqualTo(401);
        assertThat(login("10.9.0.4", third, PW)).isEqualTo(200);
        assertThat(login("10.9.0.4", third, "x3")).isEqualTo(401);
        assertThat(login("10.9.0.4", third, "x4")).isEqualTo(401);
        assertThat(login("10.9.0.4", third, PW)).isEqualTo(200);
        // an unknown account counts like a known one and says the same thing
        for (int i = 0; i < 3; i++) assertThat(login("10.9.0.5", "nobody-" + user, "x")).isEqualTo(401);
        assertThat(login("10.9.0.5", "nobody-" + user, "x")).isEqualTo(429);
    }

    @Test
    void oneAddressTryingManyAccountsIsStoppedAndManyAddressesTryingOneAccountToo() throws Exception {
        // 30 failures per address (3 x 10)
        for (int i = 0; i < 30; i++) assertThat(login("10.9.1.1", "ghost" + i + run, "x")).isEqualTo(401);
        assertThat(login("10.9.1.1", "ghost-final" + run, "x")).isEqualTo(429);
        assertThat(login("10.9.1.2", "ghost-final" + run, "x")).isEqualTo(401);
        // 12 failures per account (3 x 4) from different addresses
        for (int i = 0; i < 12; i++) assertThat(login("10.9.2." + i, "victim" + run, "x")).isEqualTo(401);
        assertThat(login("10.9.2.100", "victim" + run, "x")).isEqualTo(429);
    }

    @Test
    void newAccountsAreLimitedPerAddress() throws Exception {
        for (int i = 0; i < 4; i++) {
            String u = uniq("rg");
            assertThat(post("10.9.3.1", "/api/register", Map.of("firstName", "R", "username", u, "password", PW, "email", u + "@example.test")).getStatus()).isEqualTo(200);
        }
        String u = uniq("rg");
        MockHttpServletResponse refused = post("10.9.3.1", "/api/register", Map.of("firstName", "R", "username", u, "password", PW, "email", u + "@example.test"));
        assertThat(refused.getStatus()).isEqualTo(429);
        assertThat(count("select count(*) from users where username = ?", u)).isZero();
        assertThat(post("10.9.3.2", "/api/register", Map.of("firstName", "R", "username", u, "password", PW, "email", u + "@example.test")).getStatus()).isEqualTo(200);
    }

    @Test
    void forgottenPasswordContactAndVerificationAreLimitedToo() throws Exception {
        // forgotten password: 5 requests per address per 15 minutes, always the same answer
        int accepted = 0;
        int limited = 0;
        for (int i = 0; i < 8; i++) {
            int status = post("10.9.4.1", "/api/auth/forgot-password", Map.of("usernameOrEmail", "someone" + i + run)).getStatus();
            if (status == 202) accepted++;
            else if (status == 429) limited++;
        }
        assertThat(accepted).isBetween(1, 7);
        assertThat(limited).isGreaterThanOrEqualTo(1);
        // e-mail confirmation links: tried over and over from one address is refused
        int verifyLimited = 0;
        for (int i = 0; i < 40; i++) {
            if (post("10.9.4.2", "/api/auth/verify-email", Map.of("token", "t".repeat(30) + i)).getStatus() == 429) verifyLimited++;
        }
        assertThat(verifyLimited).isGreaterThanOrEqualTo(1);
        // the public contact form
        int contactLimited = 0;
        for (int i = 0; i < 30; i++) {
            int status = post("10.9.4.3", "/api/public/contact", Map.of("name", "A", "email", "a@example.test", "subject", "Hello", "message", "A message long enough to pass " + i)).getStatus();
            if (status == 429) contactLimited++;
        }
        assertThat(contactLimited).isGreaterThanOrEqualTo(1);
        // the public verification page (3 a minute in this class)
        int verifyPage = 0;
        for (int i = 0; i < 6; i++) {
            var r = mvc.perform(request(HttpMethod.GET, java.net.URI.create("/api/public/verify/QM-AAAA-BBBB")).with(x -> {
                x.setRemoteAddr("10.9.4.4");
                return x;
            })).andReturn().getResponse();
            if (r.getStatus() == 429) verifyPage++;
        }
        assertThat(verifyPage).isGreaterThanOrEqualTo(2);
    }
}
