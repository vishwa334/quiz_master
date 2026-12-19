package com.project.quizmasterbackend.email;

import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.PlatformSetting;
import com.project.quizmasterbackend.repository.PlatformSettingRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * Who emails come from. The platform admin may set the sender name and address on the platform settings screen (platform_setting keys
 * mailFromName and mailFromAddress); with nothing saved the app.mail.from and app.mail.from-name settings apply, exactly as before.
 * Read at most every 30 seconds by the dispatcher, so a saved change reaches the next batch.
 */
@Component
public class MailIdentity {

    public static final String NAME_KEY = "mailFromName";
    public static final String ADDRESS_KEY = "mailFromAddress";
    static final long CACHE_MILLIS = 30_000;

    private record Pair(String name, String address, long until) {
    }

    private final MailProperties properties;
    private final PlatformSettingRepository settings;
    private volatile Pair cached;

    public MailIdentity(MailProperties properties, PlatformSettingRepository settings) {
        this.properties = properties;
        this.settings = settings;
    }

    public String fromName() {
        return current().name();
    }

    public String fromAddress() {
        return current().address();
    }

    private Pair current() {
        Pair c = cached;
        long now = System.currentTimeMillis();
        if (c != null && now < c.until()) return c;
        Pair fresh = load(now);
        cached = fresh;
        return fresh;
    }

    private Pair load(long now) {
        String name = settings.findById(NAME_KEY).map(PlatformSetting::getValue).filter(s -> !s.isBlank()).orElse(properties.getFromName());
        String address = settings.findById(ADDRESS_KEY).map(PlatformSetting::getValue).filter(s -> !s.isBlank()).orElse(properties.getFrom());
        return new Pair(name, address, now + CACHE_MILLIS);
    }

    /** Saves the sender (blank = go back to the configured one). Name up to 100 characters on one line; the address must be a valid email address. */
    @Transactional
    public void save(String name, String address, long actorUserId) {
        String n = name == null ? "" : name.trim();
        String a = address == null ? "" : address.trim();
        if (n.length() > 100 || n.contains("\r") || n.contains("\n")) throw new FieldValidationException("senderName", "Use one line of at most 100 characters");
        if (!a.isEmpty() && !EmailService.isValidAddress(a)) throw new FieldValidationException("senderAddress", "is not a valid email address");
        put(NAME_KEY, n, actorUserId);
        put(ADDRESS_KEY, a, actorUserId);
        cached = null;
    }

    private void put(String key, String value, long actorUserId) {
        if (value.isEmpty()) {
            settings.findById(key).ifPresent(settings::delete);
            return;
        }
        PlatformSetting row = settings.findById(key).orElseGet(() -> {
            PlatformSetting s = new PlatformSetting();
            s.setKey(key);
            return s;
        });
        row.setValue(value);
        row.setUpdatedBy(actorUserId);
        row.setUpdatedAt(Instant.now());
        settings.save(row);
    }

    /** For tests and the settings screen: forget the cached sender. */
    public void evict() {
        cached = null;
    }

}
