package com.project.quizmasterbackend.email;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

/**
 * The ONLY way the application sends email: it inserts a row into the outbox and nothing more. The insert joins the
 * caller's transaction, so if the business action rolls back no email exists. The scheduler ({@link EmailDispatcher})
 * does the actual sending later.
 */
@Service
public class EmailService {

    static final int MAX_ADDRESS = 255;
    static final int MAX_NAME = 200;
    static final int MAX_SUBJECT = 300;

    private final EmailOutboxRepository outbox;
    private final EmailTemplates templates;
    private final EmailAttachmentRepository attachments;

    public EmailService(EmailOutboxRepository outbox, EmailTemplates templates, EmailAttachmentRepository attachments) {
        this.outbox = outbox;
        this.templates = templates;
        this.attachments = attachments;
    }

    /**
     * Renders the template and queues the email (status QUEUED, due now).
     *
     * @return the outbox id; when {@code request.dedupeKey()} was already queued, the id of the existing email
     * @throws IllegalArgumentException for an unknown template, a missing template variable or an invalid recipient
     */
    @Transactional
    public long queue(EmailRequest request) {
        return queue(request, EmailStatus.QUEUED, null);
    }

    /**
     * Records an email the recipient switched off: the row is rendered like any other but ends in SKIPPED_PREFERENCE, so the admin
     * log shows what was not sent and why. It is never claimed by the dispatcher. The dedupe key still applies.
     */
    @Transactional
    public long queueSkipped(EmailRequest request, String reason) {
        return queue(request, EmailStatus.SKIPPED_PREFERENCE, reason);
    }

    private long queue(EmailRequest request, EmailStatus status, String reason) {
        if (request == null) throw new IllegalArgumentException("Email request is required");
        String to = cleanAddress(request.toAddress());
        String toName = cleanName(request.toName());
        String dedupe = request.dedupeKey() == null || request.dedupeKey().isBlank() ? null : request.dedupeKey().trim();
        if (dedupe != null) {
            if (dedupe.length() > 200) throw new IllegalArgumentException("Dedupe key too long");
            var existing = outbox.findByDedupeKey(dedupe);
            if (existing.isPresent()) return existing.get().getId();
        }
        EmailTemplates.Rendered rendered = templates.render(request.template(), request.variables());

        EmailOutbox row = new EmailOutbox();
        row.setOrganisationId(request.organisationId());
        row.setTemplate(request.template());
        row.setToAddress(to);
        row.setToName(toName);
        row.setSubject(rendered.subject().length() > MAX_SUBJECT ? rendered.subject().substring(0, MAX_SUBJECT) : rendered.subject());
        row.setBodyText(rendered.text());
        row.setBodyHtml(rendered.html());
        row.setStatus(status);
        row.setNextAttemptAt(Instant.now());
        row.setCreatedBy(request.createdBy());
        row.setDedupeKey(dedupe);
        if (reason != null) row.setLastError(reason.length() > 500 ? reason.substring(0, 500) : reason);
        long id = outbox.save(row).getId();
        if (status == EmailStatus.QUEUED) {
            for (EmailAttachmentRef ref : request.attachments()) {
                EmailAttachment a = new EmailAttachment();
                a.setOutboxId(id);
                a.setFilename(ref.filename().length() > 200 ? ref.filename().substring(0, 200) : ref.filename());
                a.setKind(ref.kind());
                a.setRefId(ref.refId());
                attachments.save(a);
            }
        }
        return id;
    }

    private static String cleanAddress(String address) {
        if (address == null || address.isBlank()) throw new IllegalArgumentException("Recipient address is required");
        String a = address.trim();
        if (!isValidAddress(a)) throw new IllegalArgumentException("Recipient address is not valid");
        return a;
    }

    /** The exact rule {@link #queue} applies to a recipient; callers (the member import) check with it before queuing. */
    public static boolean isValidAddress(String address) {
        if (address == null) return false;
        String a = address.trim();
        return a.length() <= MAX_ADDRESS
                && a.matches("[^\\s@<>\",;:()\\[\\]\\\\]+@[^\\s@<>\",;:()\\[\\]\\\\]+\\.[^\\s@<>\",;:()\\[\\]\\\\]+");
    }

    private static String cleanName(String name) {
        if (name == null || name.isBlank()) return null;
        String n = name.replaceAll("[\\r\\n]+", " ").trim();
        return n.length() > MAX_NAME ? n.substring(0, MAX_NAME) : n;
    }
}
