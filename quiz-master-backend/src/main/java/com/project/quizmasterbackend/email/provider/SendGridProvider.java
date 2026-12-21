package com.project.quizmasterbackend.email.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.MailProperties;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** SENDGRID: POST {base}/v3/mail/send with a bearer API key, via Spring RestClient (no SendGrid SDK). 202 = accepted. */
public class SendGridProvider implements EmailProvider {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final RestClient client;

    public SendGridProvider(RestClient client) {
        this.client = client;
    }

    public static SendGridProvider create(MailProperties.Sendgrid settings) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(30_000);
        RestClient client = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(settings.getBaseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + settings.getApiKey().trim())
                .build();
        return new SendGridProvider(client);
    }

    @Override
    public MailProviderType type() {
        return MailProviderType.SENDGRID;
    }

    @Override
    public SendResult send(OutgoingEmail email) {
        Map<String, Object> to = new LinkedHashMap<>();
        to.put("email", email.toAddress());
        if (email.toName() != null && !email.toName().isBlank()) to.put("name", email.toName());
        Map<String, Object> from = new LinkedHashMap<>();
        from.put("email", email.fromAddress());
        if (email.fromName() != null && !email.fromName().isBlank()) from.put("name", email.fromName());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("personalizations", List.of(Map.of("to", List.of(to))));
        body.put("from", from);
        body.put("subject", email.subject());
        // SendGrid requires text/plain before text/html.
        body.put("content", List.of(Map.of("type", "text/plain", "value", email.bodyText()),
                Map.of("type", "text/html", "value", email.bodyHtml())));
        if (!email.attachments().isEmpty()) {
            List<Map<String, Object>> files = new ArrayList<>();
            for (OutgoingEmail.Attachment a : email.attachments()) {
                Map<String, Object> f = new LinkedHashMap<>();
                f.put("content", java.util.Base64.getEncoder().encodeToString(a.content()));
                f.put("type", a.contentType());
                f.put("filename", a.filename());
                f.put("disposition", "attachment");
                files.add(f);
            }
            body.put("attachments", files);
        }
        try {
            return client.post().uri("/v3/mail/send").contentType(MediaType.APPLICATION_JSON).body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status >= 200 && status < 300) {
                            String id = response.getHeaders().getFirst("X-Message-Id");
                            return SendResult.success(id == null ? "" : id);
                        }
                        return classify(status, readErrors(response.getBody()));
                    });
        } catch (RestClientException e) {
            // Connection refused, DNS failure, connect or read timeout.
            return SendResult.retryable("Could not reach SendGrid (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** 429, 408 and 5xx are retryable; every other non-2xx answer is permanent. */
    static SendResult classify(int status, String detail) {
        String suffix = detail.isBlank() ? "" : ": " + detail;
        if (status == 429 || status == 408 || status >= 500) {
            return SendResult.retryable("SendGrid HTTP " + status + suffix);
        }
        return SendResult.permanent("SendGrid HTTP " + status + suffix);
    }

    /** The "errors[].message" texts SendGrid returns (never the request, so no addresses or bodies). */
    private static String readErrors(java.io.InputStream in) {
        try {
            JsonNode root = JSON.readTree(new String(in.readNBytes(8192), StandardCharsets.UTF_8));
            List<String> messages = new ArrayList<>();
            for (JsonNode e : root.path("errors")) {
                String m = e.path("message").asText("");
                if (!m.isBlank()) messages.add(m);
            }
            String joined = String.join("; ", messages);
            return joined.length() > 300 ? joined.substring(0, 300) : joined;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }
}
