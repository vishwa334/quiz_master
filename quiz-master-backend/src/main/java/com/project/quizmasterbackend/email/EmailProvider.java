package com.project.quizmasterbackend.email;

/**
 * One way of delivering email. To add a provider (for example the reserved CLOUDFLARE): write one class implementing
 * this interface, annotate it with {@code @Component} and {@code @RequiresSettings} naming the properties it needs,
 * return its {@link MailProviderType}, and add its settings to {@link MailProperties}. The {@link ProviderRegistry}
 * picks it up; nothing else changes.
 * <p>
 * Implementations must never throw for a delivery problem (return {@link SendResult#retryable} or
 * {@link SendResult#permanent}) and must never log keys, passwords or bodies.
 */
public interface EmailProvider {

    MailProviderType type();

    default String name() {
        return type().name();
    }

    SendResult send(OutgoingEmail email);
}
