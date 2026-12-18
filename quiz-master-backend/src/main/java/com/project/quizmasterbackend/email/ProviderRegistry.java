package com.project.quizmasterbackend.email;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The providers that are configured, and which one is primary and backup. Startup fails with a clear message when
 * MAIL_PROVIDER or MAIL_BACKUP_PROVIDER names something that is unknown, not written yet (CLOUDFLARE) or not
 * configured. Attempts 1-2 use the primary, attempts 3-5 the backup (when set).
 */
@Component
public class ProviderRegistry {

    private static final Logger log = LoggerFactory.getLogger(ProviderRegistry.class);

    /** Attempts that use the primary provider before falling back to the backup. */
    public static final int PRIMARY_ATTEMPTS = 2;

    private final Map<MailProviderType, EmailProvider> available = new EnumMap<>(MailProviderType.class);
    private final MailProviderType primaryType;
    private final MailProviderType backupType;

    public ProviderRegistry(List<EmailProvider> providers, MailProperties properties) {
        for (EmailProvider p : providers) available.put(p.type(), p);
        this.primaryType = select(properties.getProvider(), "MAIL_PROVIDER", MailProviderType.DEV);
        this.backupType = select(properties.getBackupProvider(), "MAIL_BACKUP_PROVIDER", null);
        if (backupType != null && backupType == primaryType) {
            throw new IllegalStateException("MAIL_BACKUP_PROVIDER must differ from MAIL_PROVIDER (both are " + primaryType + ")");
        }
        log.info("Email providers: primary={}, backup={}", primaryType, backupType == null ? "none" : backupType);
    }

    private MailProviderType select(String value, String setting, MailProviderType fallback) {
        MailProviderType type = MailProviderType.parse(value, setting);
        if (type == null) return fallback;
        if (type == MailProviderType.CLOUDFLARE && !available.containsKey(type)) {
            throw new IllegalStateException("Cloudflare provider not available yet (" + setting + "=CLOUDFLARE). Use DEV, GMAIL, SES or SENDGRID.");
        }
        if (!available.containsKey(type)) {
            throw new IllegalStateException(setting + "=" + type + " is selected but not configured: set " + type.requiredSettings());
        }
        return type;
    }

    public EmailProvider primary() {
        return available.get(primaryType);
    }

    public Optional<EmailProvider> backup() {
        return Optional.ofNullable(backupType).map(available::get);
    }

    /** Provider planned for the given attempt number (1-based): primary for 1-2, backup (if any) for 3-5. */
    public EmailProvider forAttempt(int attemptNo) {
        return attemptNo > PRIMARY_ATTEMPTS ? backup().orElse(primary()) : primary();
    }

    /** The other configured provider (primary when given the backup and the other way round), if any. */
    public Optional<EmailProvider> alternativeTo(EmailProvider chosen) {
        if (backupType == null) return Optional.empty();
        return Optional.of(chosen.type() == primaryType ? available.get(backupType) : primary());
    }

    /** Active providers (primary first, then backup) for the config screen. */
    public List<EmailProvider> active() {
        return backup().map(b -> List.of(primary(), b)).orElse(List.of(primary()));
    }

    public MailProviderType primaryType() {
        return primaryType;
    }

    public MailProviderType backupType() {
        return backupType;
    }
}
