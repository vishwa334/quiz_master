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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

/** The Cloudflare adapter against a simulated HTTP server (no network). */
class CloudflareProviderTest {

    static final String URL = "https://api.cloudflare.com/client/v4/accounts/acc-1/email/sending/send";

    private MockRestServiceServer server;
    private CloudflareProvider provider;

    private final OutgoingEmail email = new OutgoingEmail(7, "no-reply@quizmaster.local", "Quiz Master",
            "pat@example.test", "Pat", "Hello", "plain body", "<p>html body</p>");

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("https://api.cloudflare.com").defaultHeader("Authorization", "Bearer test-token");
        server = MockRestServiceServer.bindTo(builder).build();
        provider = new CloudflareProvider(builder.build(), "acc-1");
    }

    @Test
    void acceptedCarriesTheMessageIdAndTheRequestHasTheDocumentedShape() {
        server.expect(requestTo(URL))
                .andExpect(method(org.springframework.http.HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer test-token"))
                .andExpect(jsonPath("$.to").value("pat@example.test"))
                .andExpect(jsonPath("$.from").value("no-reply@quizmaster.local"))
                .andExpect(jsonPath("$.subject").value("Hello"))
                .andExpect(jsonPath("$.html").value("<p>html body</p>"))
                .andExpect(jsonPath("$.text").value("plain body"))
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"success\":true,\"errors\":[],\"result\":{\"message_id\":\"cf-123\",\"delivered\":[\"pat@example.test\"],\"permanent_bounces\":[],\"queued\":[],\"suppressed_recipients\":[]}}"));
        SendResult r = provider.send(email);
        assertThat(r.ok()).isTrue();
        assertThat(r.messageId()).isEqualTo("cf-123");
        server.verify();
    }

    @Test
    void attachmentsAreSentBase64WithTheirNameAndType() {
        OutgoingEmail withPdf = new OutgoingEmail(8, "no-reply@quizmaster.local", "Quiz Master", "pat@example.test", "Pat", "Receipt", "t", "<p>h</p>",
                List.of(new OutgoingEmail.Attachment("receipt.pdf", "application/pdf", new byte[]{1, 2, 3})));
        server.expect(requestTo(URL))
                .andExpect(jsonPath("$.attachments[0].filename").value("receipt.pdf"))
                .andExpect(jsonPath("$.attachments[0].type").value("application/pdf"))
                .andExpect(jsonPath("$.attachments[0].content").value("AQID"))
                .andExpect(jsonPath("$.attachments[0].disposition").value("attachment"))
                .andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON).body("{\"success\":true,\"result\":{\"message_id\":\"m\"}}"));
        assertThat(provider.send(withPdf).ok()).isTrue();
    }

    @Test
    void aRecipientThatBouncedOrIsSuppressedIsPermanentEvenOn200() {
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                .body("{\"success\":true,\"result\":{\"message_id\":\"m\",\"permanent_bounces\":[\"PAT@example.test\"]}}"));
        SendResult bounced = provider.send(email);
        assertThat(bounced.ok()).isFalse();
        assertThat(bounced.retryable()).isFalse();
        server.reset();
        server.expect(requestTo(URL)).andRespond(withStatus(HttpStatus.OK).contentType(MediaType.APPLICATION_JSON)
                .body("{\"success\":true,\"result\":{\"message_id\":\"m\",\"suppressed_recipients\":[\"pat@example.test\"]}}"));
        SendResult suppressed = provider.send(email);
        assertThat(suppressed.ok()).isFalse();
        assertThat(suppressed.retryable()).isFalse();
    }

    @Test
    void throttlingNotReadyAndServerErrorsAreRetryable() {
        for (HttpStatus s : new HttpStatus[]{HttpStatus.TOO_MANY_REQUESTS, HttpStatus.CONFLICT, HttpStatus.REQUEST_TIMEOUT, HttpStatus.INTERNAL_SERVER_ERROR,
                HttpStatus.SERVICE_UNAVAILABLE}) {
            server.reset();
            server.expect(requestTo(URL)).andRespond(withStatus(s));
            SendResult r = provider.send(email);
            assertThat(r.ok()).isFalse();
            assertThat(r.retryable()).as("HTTP %s", s.value()).isTrue();
        }
    }

    @Test
    void badRequestAuthAndPermissionErrorsArePermanentAndNeverEchoTheRequest() {
        for (HttpStatus s : new HttpStatus[]{HttpStatus.BAD_REQUEST, HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN, HttpStatus.NOT_FOUND}) {
            server.reset();
            server.expect(requestTo(URL)).andRespond(withStatus(s).contentType(MediaType.APPLICATION_JSON)
                    .body("{\"success\":false,\"errors\":[{\"code\":10102,\"message\":\"email.sending.error.authentication.forbidden\"}],\"result\":null}"));
            SendResult r = provider.send(email);
            assertThat(r.ok()).isFalse();
            assertThat(r.retryable()).as("HTTP %s", s.value()).isFalse();
            assertThat(r.error()).contains("email.sending.error.authentication.forbidden").doesNotContain("pat@example.test").doesNotContain("test-token");
        }
    }

    @Test
    void aConnectionProblemIsRetryable() {
        server.expect(requestTo(URL)).andRespond(request -> {
            throw new IOException("connection reset");
        });
        SendResult r = provider.send(email);
        assertThat(r.ok()).isFalse();
        assertThat(r.retryable()).isTrue();
    }
}
