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
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * CLOUDFLARE: Cloudflare Email Service (Email Sending), plain REST via Spring RestClient (no SDK):
 * {@code POST {base}/client/v4/accounts/{accountId}/email/sending/send} with a bearer API token and a JSON body
 * {to, from, subject, html, text, attachments[]}. HTTP 200 with success=true means accepted; an address listed in
 * result.permanent_bounces or result.suppressed_recipients is a permanent failure even then. 429, 408, 409 (sending not ready) and 5xx
 * are retryable (a daily cap at 429 lets the registry fall back to the backup provider); every other error is permanent.
 * The sender domain must be onboarded in Cloudflare. Never logs the token, addresses or bodies.
 */
public class CloudflareProvider implements EmailProvider {

    private static final ObjectMapper JSON = new ObjectMapper();
    private final RestClient client;
    private final String path;

    public CloudflareProvider(RestClient client, String accountId) {
        this.client = client;
        this.path = "/client/v4/accounts/" + accountId.trim() + "/email/sending/send";
    }

    public static CloudflareProvider create(MailProperties.Cloudflare settings) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(10_000);
        factory.setReadTimeout(30_000);
        RestClient client = RestClient.builder()
                .requestFactory(factory)
                .baseUrl(settings.getBaseUrl())
                .defaultHeader(HttpHeaders.AUTHORIZATION, "Bearer " + settings.getApiToken().trim())
                .build();
        return new CloudflareProvider(client, settings.getAccountId());
    }

    @Override
    public MailProviderType type() {
        return MailProviderType.CLOUDFLARE;
    }

    @Override
    public SendResult send(OutgoingEmail email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("to", email.toAddress());
        body.put("from", email.fromAddress());
        body.put("subject", email.subject());
        body.put("html", email.bodyHtml());
        body.put("text", email.bodyText());
        if (!email.attachments().isEmpty()) {
            List<Map<String, Object>> files = new ArrayList<>();
            for (OutgoingEmail.Attachment a : email.attachments()) {
                Map<String, Object> f = new LinkedHashMap<>();
                f.put("content", Base64.getEncoder().encodeToString(a.content()));
                f.put("filename", a.filename());
                f.put("type", a.contentType());
                f.put("disposition", "attachment");
                files.add(f);
            }
            body.put("attachments", files);
        }
        try {
            return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body)
                    .exchange((request, response) -> {
                        int status = response.getStatusCode().value();
                        String text = read(response.getBody());
                        if (status >= 200 && status < 300) return interpretSuccess(text, email.toAddress());
                        return classify(status, errorsOf(text));
                    });
        } catch (RestClientException e) {
            // Connection refused, DNS failure, connect or read timeout.
            return SendResult.retryable("Could not reach Cloudflare (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** 2xx: accepted unless the recipient bounced or is suppressed; success=false in the body is an error. */
    static SendResult interpretSuccess(String text, String recipient) {
        try {
            JsonNode root = JSON.readTree(text);
            if (root.has("success") && !root.path("success").asBoolean(true)) return SendResult.permanent("Cloudflare refused the email" + suffix(errorsOf(text)));
            JsonNode result = root.path("result");
            if (contains(result.path("permanent_bounces"), recipient)) return SendResult.permanent("Cloudflare reported a permanent bounce for the recipient");
            if (contains(result.path("suppressed_recipients"), recipient)) return SendResult.permanent("The recipient is suppressed at Cloudflare");
            return SendResult.success(result.path("message_id").asText(""));
        } catch (IOException | RuntimeException e) {
            // Accepted (2xx) but the answer was not readable: do not send it twice.
            return SendResult.success("");
        }
    }

    /** 429, 408, 409 and 5xx are retryable; every other non-2xx answer is permanent. */
    static SendResult classify(int status, String detail) {
        String suffix = suffix(detail);
        if (status == 429 || status == 408 || status == 409 || status >= 500) return SendResult.retryable("Cloudflare HTTP " + status + suffix);
        return SendResult.permanent("Cloudflare HTTP " + status + suffix);
    }

    private static String suffix(String detail) {
        return detail == null || detail.isBlank() ? "" : ": " + detail;
    }

    private static boolean contains(JsonNode list, String address) {
        for (JsonNode n : list) if (n.asText("").toLowerCase(Locale.ROOT).equals(address.toLowerCase(Locale.ROOT))) return true;
        return false;
    }

    private static String read(java.io.InputStream in) {
        try {
            return new String(in.readNBytes(65536), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /** The "errors[].message" texts Cloudflare returns (never the request, so no addresses or bodies). */
    static String errorsOf(String text) {
        try {
            JsonNode root = JSON.readTree(text);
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
