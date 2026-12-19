package com.project.quizmasterbackend.email;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.DevMailboxDetailView;
import com.project.quizmasterbackend.dto.DevMailboxView;
import com.project.quizmasterbackend.dto.EmailAttemptView;
import com.project.quizmasterbackend.dto.EmailConfigView;
import com.project.quizmasterbackend.dto.EmailDetailView;
import com.project.quizmasterbackend.dto.EmailView;
import com.project.quizmasterbackend.dto.OrgEmailView;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Platform admin: look at the outbox, retry/cancel, test email, config, dev mailbox. College admin: own emails. */
@Service
public class EmailAdminService {

    private final EmailOutboxRepository outbox;
    private final EmailAttemptRepository attempts;
    private final DevMailboxRepository devMailbox;
    private final EmailService emails;
    private final ProviderRegistry registry;
    private final MailProperties properties;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final org.springframework.core.env.Environment env;
    private final EmailAttachmentRepository attachments;
    private final DevMailboxAttachmentRepository devAttachments;
    private MailIdentity identity;

    /** The sender saved on the platform settings screen (shown instead of the configured one when there is one). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setIdentity(MailIdentity identity) {
        this.identity = identity;
    }

    public EmailAdminService(EmailOutboxRepository outbox, EmailAttemptRepository attempts, DevMailboxRepository devMailbox,
                             EmailService emails, ProviderRegistry registry, MailProperties properties,
                             AuditService audit, TenantLookup lookup, org.springframework.core.env.Environment env,
                             EmailAttachmentRepository attachments, DevMailboxAttachmentRepository devAttachments) {
        this.attachments = attachments;
        this.devAttachments = devAttachments;
        this.outbox = outbox;
        this.attempts = attempts;
        this.devMailbox = devMailbox;
        this.emails = emails;
        this.registry = registry;
        this.properties = properties;
        this.audit = audit;
        this.lookup = lookup;
        this.env = env;
    }

    // ------------------------------------------------------------------ platform admin

    @Transactional(readOnly = true)
    public CursorPage<EmailView> list(EmailStatus status, String provider, String q, Long cursor, int limit) {
        Specification<EmailOutbox> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (SpecSupport.hasText(provider)) p.add(cb.equal(root.get("providerUsed"), provider.trim().toUpperCase(Locale.ROOT)));
            if (SpecSupport.hasText(q)) {
                String like = SpecSupport.containsPattern(q);
                p.add(cb.or(SpecSupport.containsIgnoreCase(cb, root.get("toAddress"), like),
                        SpecSupport.containsIgnoreCase(cb, root.get("subject"), like)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<EmailOutbox> rows = CursorPaging.fetch(outbox, spec, cursor, limit);
        return CursorPaging.page(rows, limit, EmailOutbox::getId, page -> page.stream().map(EmailView::from).toList());
    }

    @Transactional(readOnly = true)
    public EmailDetailView detail(long id) {
        EmailOutbox row = outbox.findById(id).orElseThrow(() -> new NotFoundException("Email", id));
        List<EmailAttemptView> history = attempts.findByOutboxIdOrderByAttemptNoAsc(id).stream().map(EmailAttemptView::from).toList();
        List<EmailDetailView.Attachment> files = attachments.findByOutboxIdOrderByIdAsc(id).stream()
                .map(a -> new EmailDetailView.Attachment(a.getKind().name(), a.getFilename(), a.getRefId())).toList();
        return new EmailDetailView(EmailView.from(row), history, files);
    }

    /** FAILED -> QUEUED with attempts reset. Any other state: 409. */
    @Transactional
    public EmailView retry(long id) {
        EmailOutbox row = outbox.findForUpdate(id).orElseThrow(() -> new NotFoundException("Email", id));
        row.moveTo(EmailStatus.QUEUED);
        row.setAttempts(0);
        row.setNextAttemptAt(Instant.now());
        row.setLastError(null);
        row.setClaimedAt(null);
        audit.record(lookup.context().userId(), row.getOrganisationId(), AuditAction.EMAIL_RETRIED, "EMAIL", row.getId(), "template=" + row.getTemplate());
        return EmailView.from(row);
    }

    /** QUEUED, RETRYING or FAILED -> CANCELLED. SENDING and final states: 409. */
    @Transactional
    public EmailView cancel(long id) {
        EmailOutbox row = outbox.findForUpdate(id).orElseThrow(() -> new NotFoundException("Email", id));
        row.moveTo(EmailStatus.CANCELLED);
        row.setClaimedAt(null);
        audit.record(lookup.context().userId(), row.getOrganisationId(), AuditAction.EMAIL_CANCELLED, "EMAIL", row.getId(), "template=" + row.getTemplate());
        return EmailView.from(row);
    }

    @Transactional
    public EmailView queueTest(String to) {
        long actor = lookup.context().userId();
        long id = emails.queue(new EmailRequest("test-email", Map.of(
                "requestedBy", "a platform admin",
                "sentOn", LocalDate.now(ZoneOffset.UTC).toString(),
                "provider", registry.primaryType().name()), to, null, null, actor, null));
        audit.record(actor, null, AuditAction.EMAIL_TEST_QUEUED, "EMAIL", id, "template=test-email");
        return EmailView.from(outbox.findById(id).orElseThrow());
    }

    @Transactional(readOnly = true)
    public EmailConfigView config() {
        Instant since = EmailDispatcher.startOfTodayUtc();
        List<EmailConfigView.ProviderUsage> usage = new ArrayList<>();
        for (EmailProvider p : registry.active()) {
            usage.add(new EmailConfigView.ProviderUsage(p.name(), p.type() == registry.primaryType() ? "ACTIVE" : "BACKUP",
                    properties.dailyLimitFor(p.type()), attempts.countSuccessSince(p.name(), since)));
        }
        boolean scheduler = Boolean.parseBoolean(env.getProperty("app.scheduling.enabled", "true"));
        return new EmailConfigView(registry.primaryType().name(), registry.backupType() == null ? null : registry.backupType().name(),
                identity == null ? properties.getFrom() : identity.fromAddress(), identity == null ? properties.getFromName() : identity.fromName(),
                properties.getPollInterval().toString(),
                properties.getBatchSize(), Backoff.MAX_ATTEMPTS, scheduler, usage);
    }

    @Transactional(readOnly = true)
    public CursorPage<DevMailboxView> devMailbox(Long cursor, int limit) {
        List<DevMailboxMessage> rows = CursorPaging.fetch(devMailbox, null, cursor, limit);
        return CursorPaging.page(rows, limit, DevMailboxMessage::getId, page -> page.stream().map(DevMailboxView::from).toList());
    }

    @Transactional(readOnly = true)
    public DevMailboxDetailView devMailboxMessage(long id) {
        return devMailbox.findById(id)
                .map(m -> DevMailboxDetailView.from(m, devAttachments.summariesOf(id).stream()
                        .map(r -> new DevMailboxDetailView.AttachmentInfo((String) r[0], (String) r[1], (Integer) r[2])).toList()))
                .orElseThrow(() -> new NotFoundException("Dev mailbox message", id));
    }

    // ------------------------------------------------------------------ college admin

    /** Emails of the caller's own organisation only (organisation from the TenantContext). */
    @Transactional(readOnly = true)
    public CursorPage<OrgEmailView> listForOrganisation(Long cursor, int limit) {
        long orgId = lookup.organisationId();
        Specification<EmailOutbox> spec = (root, query, cb) -> cb.equal(root.get("organisationId"), orgId);
        List<EmailOutbox> rows = CursorPaging.fetch(outbox, spec, cursor, limit);
        return CursorPaging.page(rows, limit, EmailOutbox::getId, page -> page.stream().map(OrgEmailView::from).toList());
    }
}
