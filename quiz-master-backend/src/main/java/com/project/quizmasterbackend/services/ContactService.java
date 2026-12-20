package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.ContactMessageView;
import com.project.quizmasterbackend.dto.ContactRequest;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.ContactMessage;
import com.project.quizmasterbackend.models.ContactStatus;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.ContactMessageRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * The public contact form. Anyone may send a message when the platform setting contactFormEnabled is on (404 CONTACT_DISABLED when
 * it is off); at most 5 an hour per address; a filled-in hidden "website" field marks a robot (answered like a success, nothing stored).
 * A stored message is emailed to every active platform admin (template contact-received) and listed in the admin screen.
 */
@Service
public class ContactService {

    static final int PER_HOUR = 5;

    private final ContactMessageRepository messages;
    private final UserRepository users;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final PlatformSettings settings;
    private final PublicRateLimiter limiter;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final String publicBaseUrl;

    public ContactService(ContactMessageRepository messages, UserRepository users, EmailService emails, MailAfterCommit mail, PlatformSettings settings,
                          PublicRateLimiter limiter, AuditService audit, TenantLookup lookup,
                          @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.messages = messages;
        this.users = users;
        this.emails = emails;
        this.mail = mail;
        this.settings = settings;
        this.limiter = limiter;
        this.audit = audit;
        this.lookup = lookup;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** True when the public page should show the form. */
    @Transactional(readOnly = true)
    public boolean enabled() {
        return settings.contactFormEnabled();
    }

    @Transactional
    public void submit(ContactRequest req, String ip) {
        if (!settings.contactFormEnabled()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CONTACT_DISABLED", "The contact form is not available.");
        }
        limiter.check("contact:ip:" + ip, PER_HOUR, Duration.ofHours(1));
        if (req.website() != null && !req.website().isBlank()) return; // robot: look successful, store nothing
        ContactMessage m = new ContactMessage();
        m.setName(clean(req.name()));
        m.setEmail(req.email().trim());
        m.setSubject(clean(req.subject()));
        m.setMessage(req.message().trim());
        m.setIp(ip == null ? null : ip.length() > 45 ? ip.substring(0, 45) : ip);
        messages.save(m);
        List<Runnable> jobs = new java.util.ArrayList<>();
        for (User admin : users.findActiveAdmins()) {
            if (!EmailService.isValidAddress(admin.getEmail())) continue;
            jobs.add(() -> emails.queue(new EmailRequest("contact-received", Map.of("senderName", m.getName(), "senderEmail", m.getEmail(),
                    "contactSubject", m.getSubject(), "contactMessage", m.getMessage(), "adminLink", publicBaseUrl + "/admin/contact-messages"),
                    admin.getEmail(), AccountEmails.nameOf(admin), null, null, "contact:" + m.getId() + ":" + admin.getUserId())));
        }
        mail.queue("contact-received", jobs);
    }

    @Transactional(readOnly = true)
    public CursorPage<ContactMessageView> list(ContactStatus status, Long cursor, int limit) {
        org.springframework.data.jpa.domain.Specification<ContactMessage> spec = (root, query, cb) -> status == null ? null : cb.equal(root.get("status"), status);
        List<ContactMessage> rows = CursorPaging.fetch(messages, spec, cursor, limit);
        return CursorPaging.page(rows, limit, ContactMessage::getId, page -> page.stream().map(ContactMessageView::from).toList());
    }

    @Transactional
    public ContactMessageView setStatus(long id, ContactStatus status) {
        ContactMessage m = messages.findById(id).orElseThrow(() -> new NotFoundException("Contact message", id));
        long actor = lookup.context().userId();
        ContactStatus before = m.getStatus();
        if (before == status) return ContactMessageView.from(m);
        m.moveTo(status, actor);
        audit.record(actor, null, AuditAction.CONTACT_MESSAGE_UPDATED, "CONTACT_MESSAGE", id, before + " -> " + status);
        return ContactMessageView.from(m);
    }

    /** One line, no line breaks (used for the name and subject, which go into email headers and subjects). */
    private static String clean(String s) {
        return s.replaceAll("[\\r\\n]+", " ").trim();
    }
}
