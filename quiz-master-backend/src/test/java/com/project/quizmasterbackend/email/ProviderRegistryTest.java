package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ProviderRegistryTest {

    static EmailProvider fake(MailProviderType type) {
        return new EmailProvider() {
            @Override public MailProviderType type() { return type; }
            @Override public SendResult send(OutgoingEmail email) { return SendResult.success("x"); }
        };
    }

    static MailProperties props(String primary, String backup) {
        MailProperties p = new MailProperties();
        p.setProvider(primary);
        p.setBackupProvider(backup);
        return p;
    }

    @Test
    void defaultIsDev() {
        var registry = new ProviderRegistry(List.of(fake(MailProviderType.DEV)), props("DEV", ""));
        assertThat(registry.primaryType()).isEqualTo(MailProviderType.DEV);
        assertThat(registry.backup()).isEmpty();
        assertThat(registry.forAttempt(5).type()).isEqualTo(MailProviderType.DEV);
    }

    @Test
    void attemptsOneAndTwoUsePrimaryThreeToFiveUseBackup() {
        var registry = new ProviderRegistry(List.of(fake(MailProviderType.DEV), fake(MailProviderType.GMAIL), fake(MailProviderType.SENDGRID)),
                props("gmail", " sendgrid "));
        assertThat(registry.forAttempt(1).type()).isEqualTo(MailProviderType.GMAIL);
        assertThat(registry.forAttempt(2).type()).isEqualTo(MailProviderType.GMAIL);
        assertThat(registry.forAttempt(3).type()).isEqualTo(MailProviderType.SENDGRID);
        assertThat(registry.forAttempt(5).type()).isEqualTo(MailProviderType.SENDGRID);
        assertThat(registry.alternativeTo(registry.primary()).orElseThrow().type()).isEqualTo(MailProviderType.SENDGRID);
        assertThat(registry.alternativeTo(registry.backup().orElseThrow()).orElseThrow().type()).isEqualTo(MailProviderType.GMAIL);
    }

    @Test
    void cloudflareWithoutCredentialsFailsStartupWithClearMessage() {
        var dev = List.of(fake(MailProviderType.DEV));
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("CLOUDFLARE", "")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("CLOUDFLARE_ACCOUNT_ID").hasMessageContaining("CLOUDFLARE_API_TOKEN");
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("DEV", "cloudflare")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MAIL_BACKUP_PROVIDER").hasMessageContaining("CLOUDFLARE_API_TOKEN");
    }

    @Test
    void anAdapterRegisteredLaterIsPickedUpWithoutOtherChanges() {
        var registry = new ProviderRegistry(List.of(fake(MailProviderType.DEV), fake(MailProviderType.CLOUDFLARE)), props("CLOUDFLARE", ""));
        assertThat(registry.primaryType()).isEqualTo(MailProviderType.CLOUDFLARE);
    }

    @Test
    void selectedButNotConfiguredNamesTheMissingSettings() {
        var dev = List.of(fake(MailProviderType.DEV));
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("GMAIL", "")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("GMAIL_USERNAME").hasMessageContaining("GMAIL_APP_PASSWORD");
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("DEV", "SENDGRID")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("MAIL_BACKUP_PROVIDER").hasMessageContaining("SENDGRID_API_KEY");
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("SES", "")))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("AWS_REGION");
    }

    @Test
    void unknownNameAndIdenticalBackupAreRejected() {
        var dev = List.of(fake(MailProviderType.DEV), fake(MailProviderType.GMAIL));
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("MAILGUN", ""))).isInstanceOf(IllegalStateException.class).hasMessageContaining("not a known provider");
        assertThatThrownBy(() -> new ProviderRegistry(dev, props("GMAIL", "GMAIL"))).isInstanceOf(IllegalStateException.class).hasMessageContaining("must differ");
    }

    @Test
    void dailyLimitsDefaultToUnlimitedAndReadFromTheMap() {
        MailProperties p = new MailProperties();
        p.getDailyLimit().put("gmail", 450);
        assertThat(p.dailyLimitFor(MailProviderType.GMAIL)).isEqualTo(450);
        assertThat(p.dailyLimitFor(MailProviderType.SES)).isZero();
    }
}
