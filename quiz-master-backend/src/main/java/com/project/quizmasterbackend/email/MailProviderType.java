package com.project.quizmasterbackend.email;

import java.util.Locale;

/** The providers MAIL_PROVIDER / MAIL_BACKUP_PROVIDER may name. */
public enum MailProviderType {
    DEV("nothing (the dev mailbox needs no settings)"),
    GMAIL("GMAIL_USERNAME and GMAIL_APP_PASSWORD"),
    SES("AWS_REGION (plus AWS_ACCESS_KEY_ID and AWS_SECRET_ACCESS_KEY, or another AWS credential source)"),
    SENDGRID("SENDGRID_API_KEY"),
    BREVO("BREVO_API_KEY"),
    /** Cloudflare Email Service (REST). Built in Phase 11; needs the owner's credentials, so it is off until they are set. */
    CLOUDFLARE("CLOUDFLARE_ACCOUNT_ID and CLOUDFLARE_API_TOKEN");

    private final String requiredSettings;

    MailProviderType(String requiredSettings) {
        this.requiredSettings = requiredSettings;
    }

    /** Names the environment variables this provider needs (used in the startup failure message). */
    public String requiredSettings() {
        return requiredSettings;
    }

    /** Case-insensitive; blank gives null; unknown names fail with a message listing the valid ones. */
    public static MailProviderType parse(String value, String settingName) {
        if (value == null || value.isBlank()) return null;
        try {
            return valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(settingName + "=" + value.trim() + " is not a known provider (use DEV, GMAIL,BREVO, SES, SENDGRID or CLOUDFLARE)");
        }
    }
}
