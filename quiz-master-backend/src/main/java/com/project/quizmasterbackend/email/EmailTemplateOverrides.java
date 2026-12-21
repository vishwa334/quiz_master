package com.project.quizmasterbackend.email;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The admin-edited version of a template, if there is one. Looked up once per minute per template (and at once after a save or
 * reset on this server), so queuing hundreds of emails does not query the database for each one.
 */
@Component
public class EmailTemplateOverrides {

    static final Duration TTL = Duration.ofSeconds(60);

    private record Entry(Optional<EmailTemplates.Parts> parts, long expiresAtMillis) {
    }

    private final EmailTemplateRepository repository;
    private final ConcurrentHashMap<String, Entry> cache = new ConcurrentHashMap<>();

    public EmailTemplateOverrides(EmailTemplateRepository repository) {
        this.repository = repository;
    }

    public Optional<EmailTemplates.Parts> find(String key) {
        long now = System.currentTimeMillis();
        Entry cached = cache.get(key);
        if (cached != null && cached.expiresAtMillis() > now) return cached.parts();
        Optional<EmailTemplates.Parts> loaded = repository.findById(key)
                .map(t -> new EmailTemplates.Parts(t.getSubject(), t.getHtmlBody(), t.getTextBody()));
        cache.put(key, new Entry(loaded, now + TTL.toMillis()));
        return loaded;
    }

    public void invalidate(String key) {
        cache.remove(key);
    }
}
