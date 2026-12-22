package com.project.quizmasterbackend.email;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/** All app.mail.* settings. Secrets come from environment variables only; nothing here is ever logged or returned by an API. */
@Getter
@Setter
@Component
@ConfigurationProperties(prefix = "app.mail")
public class MailProperties {

    /** MAIL_PROVIDER: DEV (default), GMAIL, SES, SENDGRID, CLOUDFLARE. */
    private String provider = "DEV";
    /** MAIL_BACKUP_PROVIDER: optional; used for attempts 3-5 (and when the primary's daily limit is reached). */
    private String backupProvider = "";
    private String from = "no-reply@quizmaster.local";
    private String fromName = "Quiz Master";
    private Duration pollInterval = Duration.ofSeconds(30);
    private int batchSize = 50;
    /** Successful sends per provider per UTC day; key = lower-case provider name; 0 or missing = unlimited. */
    private Map<String, Integer> dailyLimit = new HashMap<>();

    private final Gmail gmail = new Gmail();
    private final Brevo brevo = new Brevo();
    private final Ses ses = new Ses();
    private final Sendgrid sendgrid = new Sendgrid();
    private final Cloudflare cloudflare = new Cloudflare();

    public int dailyLimitFor(MailProviderType type) {
        Integer limit = dailyLimit.get(type.name().toLowerCase(Locale.ROOT));
        return limit == null ? 0 : Math.max(0, limit);
    }

    @Getter
    @Setter
    public static class Gmail {
        private String username = "";
        private String appPassword = "";
        private String host = "";
        private int port = 587;
    }

    @Getter
    @Setter
    public static class Brevo{
        private String apiKey = "";
        private String baseUrl = "";
    }

    @Getter
    @Setter
    public static class Ses {
        private String region = "";
        private String accessKeyId = "";
        private String secretAccessKey = "";
    }

    @Getter
    @Setter
    public static class Sendgrid {
        private String apiKey = "";
        private String baseUrl = "https://api.sendgrid.com";
    }

    @Getter
    @Setter
    public static class Cloudflare {
        private String accountId = "";
        private String apiToken = "";
        private String baseUrl = "https://api.cloudflare.com";
    }
}
