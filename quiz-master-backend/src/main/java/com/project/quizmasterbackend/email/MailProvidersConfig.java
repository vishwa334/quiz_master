package com.project.quizmasterbackend.email;

import com.project.quizmasterbackend.email.provider.CloudflareProvider;
import com.project.quizmasterbackend.email.provider.DevMailboxProvider;
import com.project.quizmasterbackend.email.provider.GmailSmtpProvider;
import com.project.quizmasterbackend.email.provider.SendGridProvider;
import com.project.quizmasterbackend.email.provider.SesProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Provider beans. A provider exists only when its settings are present, so ProviderRegistry can tell the owner which
 * variables are missing. To add one: add a @Bean here with its @RequiresSettings.
 */
@Configuration
public class MailProvidersConfig {

    @Bean
    public EmailProvider devMailboxProvider(DevMailboxRepository mailbox, DevMailboxAttachmentRepository attachments) {
        return new DevMailboxProvider(mailbox, attachments);
    }

    @Bean
    @RequiresSettings({"app.mail.gmail.username", "app.mail.gmail.app-password"})
    public EmailProvider gmailProvider(MailProperties properties) {
        return GmailSmtpProvider.create(properties.getGmail());
    }

    @Bean(destroyMethod = "")
    @RequiresSettings("app.mail.ses.region")
    public EmailProvider sesProvider(MailProperties properties) {
        return SesProvider.create(properties.getSes());
    }

    @Bean
    @RequiresSettings("app.mail.sendgrid.api-key")
    public EmailProvider sendgridProvider(MailProperties properties) {
        return SendGridProvider.create(properties.getSendgrid());
    }

    @Bean
    @RequiresSettings({"app.mail.cloudflare.account-id", "app.mail.cloudflare.api-token"})
    public EmailProvider cloudflareProvider(MailProperties properties) {
        return CloudflareProvider.create(properties.getCloudflare());
    }
}
