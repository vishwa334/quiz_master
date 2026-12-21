package com.project.quizmasterbackend.email;

import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

import static org.assertj.core.api.Assertions.assertThat;

/** Real Spring wiring of properties, conditional provider beans and the registry (no database needed). */
class MailStartupTest {

    @Configuration
    @EnableConfigurationProperties(MailProperties.class)
    @Import({MailProvidersConfig.class, ProviderRegistry.class})
    static class Wiring {
        @Bean
        DevMailboxRepository devMailboxRepository() {
            return Mockito.mock(DevMailboxRepository.class);
        }

        @Bean
        DevMailboxAttachmentRepository devMailboxAttachmentRepository() {
            return Mockito.mock(DevMailboxAttachmentRepository.class);
        }
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Wiring.class);

    @Test
    void defaultIsDevWithNoSettings() {
        runner.run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(ProviderRegistry.class).primaryType()).isEqualTo(MailProviderType.DEV);
            assertThat(ctx.getBeansOfType(EmailProvider.class)).hasSize(1);
        });
    }

    @Test
    void cloudflareWithoutItsCredentialsFailsStartupNamingTheVariables() {
        runner.withPropertyValues("app.mail.provider=CLOUDFLARE").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessages(ctx.getStartupFailure())).contains("CLOUDFLARE_ACCOUNT_ID").contains("CLOUDFLARE_API_TOKEN");
        });
    }

    @Test
    void cloudflareWithItsCredentialsIsAvailable() {
        runner.withPropertyValues("app.mail.provider=CLOUDFLARE", "app.mail.cloudflare.account-id=acc", "app.mail.cloudflare.api-token=tok").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(ProviderRegistry.class).primaryType()).isEqualTo(MailProviderType.CLOUDFLARE);
        });
    }

    @Test
    void providerBeansExistOnlyWhenTheirSettingsDo() {
        runner.withPropertyValues("app.mail.gmail.username=me@gmail.test", "app.mail.sendgrid.api-key=SG.x").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBeansOfType(EmailProvider.class).values()).extracting(EmailProvider::type)
                    .containsExactlyInAnyOrder(MailProviderType.DEV, MailProviderType.SENDGRID); // Gmail needs the password too
        });
    }

    @Test
    void selectedProviderWithoutSettingsFailsStartupNamingTheVariables() {
        runner.withPropertyValues("app.mail.provider=gmail", "app.mail.gmail.username=me@gmail.test").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessages(ctx.getStartupFailure())).contains("GMAIL_USERNAME and GMAIL_APP_PASSWORD");
        });
    }

    @Test
    void gmailPrimaryWithSendgridBackupWhenBothConfigured() {
        runner.withPropertyValues("app.mail.provider=GMAIL", "app.mail.backup-provider=SENDGRID",
                "app.mail.gmail.username=me@gmail.test", "app.mail.gmail.app-password=abcd efgh",
                "app.mail.sendgrid.api-key=SG.x").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            ProviderRegistry registry = ctx.getBean(ProviderRegistry.class);
            assertThat(registry.primaryType()).isEqualTo(MailProviderType.GMAIL);
            assertThat(registry.backupType()).isEqualTo(MailProviderType.SENDGRID);
        });
    }

    @Test
    void sesNeedsOnlyARegionAndUsesTheDefaultCredentialChainOtherwise() {
        runner.withPropertyValues("app.mail.provider=SES", "app.mail.ses.region=eu-west-1").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(ProviderRegistry.class).primaryType()).isEqualTo(MailProviderType.SES);
        });
    }

    private static String rootMessages(Throwable t) {
        StringBuilder b = new StringBuilder();
        for (; t != null; t = t.getCause()) b.append(t.getMessage()).append(" | ");
        return b.toString();
    }
}
