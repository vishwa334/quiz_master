package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class SendGridProviderTest {

    private MockRestServiceServer server;
    private SendGridProvider provider;

    private final OutgoingEmail email = new OutgoingEmail(7, "no-reply@quizmaster.local", "Quiz Master",
            "pat@example.test", "Pat", "Hello", "plain body", "<p>html body</p>");

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.sendgrid.com")
                .defaultHeader("Authorization", "Bearer test-key");
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new SendGridProvider(builder.build());
    }

    @Test
    void acceptedIs202AndCarriesMessageId() {
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send"))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-key"))
                .andExpect(jsonPath("$.personalizations[0].to[0].email").value("pat@example.test"))
                .andExpect(jsonPath("$.from.email").value("no-reply@quizmaster.local"))
                .andExpect(jsonPath("$.subject").value("Hello"))
                .andExpect(jsonPath("$.content[0].type").value("text/plain"))
                .andExpect(jsonPath("$.content[1].type").value("text/html"))
                .andRespond(withStatus(HttpStatus.ACCEPTED).header("X-Message-Id", "sg-123"));
        SendResult r = provider.send(email);
        assertThat(r.ok()).isTrue();
        assertThat(r.messageId()).isEqualTo("sg-123");
        server.verify();
    }

    @Test
    void tooManyRequestsAndServerErrorsAreRetryable() {
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(withStatus(HttpStatus.BAD_GATEWAY));
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(withStatus(HttpStatus.REQUEST_TIMEOUT));
        for (int i = 0; i < 3; i++) {
            SendResult r = provider.send(email);
            assertThat(r.ok()).isFalse();
            assertThat(r.retryable()).as("call %d", i).isTrue();
        }
    }

    @Test
    void otherClientErrorsArePermanentAndKeepOnlyTheErrorMessage() {
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"errors\":[{\"message\":\"The to email address is invalid.\",\"field\":\"personalizations.0.to.0.email\"}]}"));
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(withStatus(HttpStatus.FORBIDDEN));
        SendResult bad = provider.send(email);
        assertThat(bad.ok()).isFalse();
        assertThat(bad.retryable()).isFalse();
        assertThat(bad.error()).contains("400").contains("The to email address is invalid.").doesNotContain("pat@example.test");
        assertThat(provider.send(email).retryable()).isFalse();
        assertThat(provider.send(email).retryable()).isFalse();
    }

    @Test
    void networkFailureIsRetryable() {
        server.expect(requestTo("https://api.sendgrid.com/v3/mail/send")).andRespond(request -> {
            throw new IOException("connection reset");
        });
        SendResult r = provider.send(email);
        assertThat(r.ok()).isFalse();
        assertThat(r.retryable()).isTrue();
        assertThat(r.error()).doesNotContain("test-key");
    }

    @Test
    void classificationTable() {
        assertThat(SendGridProvider.classify(429, "").retryable()).isTrue();
        assertThat(SendGridProvider.classify(500, "").retryable()).isTrue();
        assertThat(SendGridProvider.classify(503, "").retryable()).isTrue();
        assertThat(SendGridProvider.classify(400, "").retryable()).isFalse();
        assertThat(SendGridProvider.classify(413, "").retryable()).isFalse();
    }
}
