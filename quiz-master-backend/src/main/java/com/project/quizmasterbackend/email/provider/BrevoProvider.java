package com.project.quizmasterbackend.email.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.MailProperties;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** BREVO: POST {base}/v3/smtp/email with an "api-key" header, via Spring RestClient (no Brevo SDK). 201 = accepted. */
public class BrevoProvider implements EmailProvider {

    private static final Logger log = LoggerFactory.getLogger(BrevoProvider.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private final RestClient client;

    public BrevoProvider(RestClient client) {
        this.client = client;
    }

    public static BrevoProvider create(MailProperties.Brevo settings) {
        String key = settings.getApiKey() == null ? "" : settings.getApiKey().trim();
        // Logs only the shape of the key, never its value.
        log.info("Brevo provider init: baseUrl={}, apiKeyLength={}, looksLikeApiKey={}, looksLikeSmtpKey={}, hasQuotesOrSpaces={}",
                settings.getBaseUrl(),
                key.length(),
                key.startsWith("xkeysib-"),
                key.startsWith("xsmtpsib-"),
                key.contains("\"") || key.contains("'") || key.contains(" "));

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(30_000);
        RestClient client = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(settings.getBaseUrl())
                .defaultHeader("api-key", key)
                .defaultHeader("accept", MediaType.APPLICATION_JSON_VALUE)
                .build();
        return new BrevoProvider(client);
    }

    @Override
    public MailProviderType type() {
        return MailProviderType.BREVO;
    }

    @Override
    public SendResult send(OutgoingEmail email) {
        Map<String, Object> sender = new LinkedHashMap<>();
        sender.put("email", email.fromAddress());
        if (email.fromName() != null && !email.fromName().isBlank()) sender.put("name", email.fromName());

        Map<String, Object> to = new LinkedHashMap<>();
        to.put("email", email.toAddress());
        if (email.toName() != null && !email.toName().isBlank()) to.put("name", email.toName());

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sender", sender);
        body.put("to", List.of(to));
        body.put("subject", email.subject());
        body.put("htmlContent", email.bodyHtml());
        body.put("textContent", email.bodyText());

        if (!email.attachments().isEmpty()) {
            List<Map<String, Object>> files = new ArrayList<>();
            for (OutgoingEmail.Attachment a : email.attachments()) {
                Map<String, Object> f = new LinkedHashMap<>();
                f.put("name", a.filename());
                f.put("content", Base64.getEncoder().encodeToString(a.content()));
                files.add(f);
            }
            body.put("attachment", files);
        }

        try {
            return client.post().uri("/v3/smtp/email").contentType(MediaType.APPLICATION_JSON).body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        if (status >= 200 && status < 300) {
                            String id = readMessageId(response.getBody());
                            log.info("Brevo accepted email: status={}, messageId={}", status, id);
                            return SendResult.success(id);
                        }
                        String detail = readError(response.getBody());
                        log.warn("Brevo rejected email: status={}, detail={}, attachments={}",
                                status, detail, email.attachments().size());
                        return classify(status, detail);
                    });
        } catch (RestClientException e) {
            // Connection refused, DNS failure, connect or read timeout.
            log.warn("Brevo unreachable: {} - {}", e.getClass().getSimpleName(), e.getMessage());
            return SendResult.retryable("Could not reach Brevo (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** 429, 408 and 5xx are retryable; every other non-2xx answer is permanent. */
    static SendResult classify(int status, String detail) {
        String suffix = detail.isBlank() ? "" : ": " + detail;
        if (status == 429 || status == 408 || status >= 500) {
            return SendResult.retryable("Brevo HTTP " + status + suffix);
        }
        return SendResult.permanent("Brevo HTTP " + status + suffix);
    }

    /** Brevo answers 201 with {"messageId":"<...>"}. */
    private static String readMessageId(java.io.InputStream in) {
        try {
            JsonNode root = JSON.readTree(new String(in.readNBytes(8192), StandardCharsets.UTF_8));
            return root.path("messageId").asText("");
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }

    /** Brevo errors look like {"code":"invalid_parameter","message":"..."}; never the request, so no addresses or bodies. */
    private static String readError(java.io.InputStream in) {
        try {
            JsonNode root = JSON.readTree(new String(in.readNBytes(8192), StandardCharsets.UTF_8));
            String code = root.path("code").asText("");
            String message = root.path("message").asText("");
            String joined = (code.isBlank() ? "" : code + " - ") + message;
            return joined.length() > 300 ? joined.substring(0, 300) : joined;
        } catch (IOException | RuntimeException e) {
            return "";
        }
    }
}