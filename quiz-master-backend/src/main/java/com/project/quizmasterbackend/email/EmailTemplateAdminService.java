package com.project.quizmasterbackend.email;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.EmailTemplateHistoryView;
import com.project.quizmasterbackend.dto.EmailTemplateItemView;
import com.project.quizmasterbackend.dto.EmailTemplatePreviewView;
import com.project.quizmasterbackend.dto.EmailTemplateRequest;
import com.project.quizmasterbackend.dto.EmailTemplateView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Platform admin: edit the text of the emails. Each template is either the built-in file (no row; today's behaviour) or an admin's
 * version. A save is validated (only the placeholders the template is sent with, no active HTML), numbered, and kept in the history;
 * "reset" removes the admin's version (the removed text is kept in the history). Previews use sample data and are never sent.
 */
@Service
public class EmailTemplateAdminService {

    private final EmailTemplateRepository templates;
    private final EmailTemplateHistoryRepository history;
    private final EmailTemplates engine;
    private final EmailTemplateCatalog catalog;
    private final EmailTemplateOverrides overrides;
    private final AuditService audit;
    private final TenantLookup lookup;

    public EmailTemplateAdminService(EmailTemplateRepository templates, EmailTemplateHistoryRepository history, EmailTemplates engine,
                                     EmailTemplateCatalog catalog, EmailTemplateOverrides overrides, AuditService audit, TenantLookup lookup) {
        this.templates = templates;
        this.history = history;
        this.engine = engine;
        this.catalog = catalog;
        this.overrides = overrides;
        this.audit = audit;
        this.lookup = lookup;
    }

    @Transactional(readOnly = true)
    public List<EmailTemplateItemView> list() {
        Map<String, EmailTemplate> saved = new java.util.HashMap<>();
        templates.findAll().forEach(t -> saved.put(t.getKey(), t));
        return catalog.entries().stream().map(e -> {
            EmailTemplate t = saved.get(e.key());
            return new EmailTemplateItemView(e.key(), e.label(), e.description(), e.critical(), t != null,
                    t == null ? null : t.getVersion(), t == null ? null : t.getUpdatedAt(), t == null ? null : t.getUpdatedBy());
        }).toList();
    }

    @Transactional(readOnly = true)
    public EmailTemplateView get(String key) {
        EmailTemplateCatalog.Entry entry = requireKey(key);
        return view(entry, templates.findById(key).orElse(null));
    }

    @Transactional
    public EmailTemplateView save(String key, EmailTemplateRequest req) {
        EmailTemplateCatalog.Entry entry = requireKey(key);
        if (req == null) throw new FieldValidationException("subject", "The subject is required");
        validate(key, req);
        long actor = lookup.context().userId();
        EmailTemplate row = templates.lockByKey(key).orElse(null);
        if (req.version() != null && req.version() != (row == null ? 0 : row.getVersion())) {
            throw new ApiException(HttpStatus.CONFLICT, "STALE_TEMPLATE", "This template was changed by someone else. Reload it and try again.");
        }
        int next = history.maxVersion(key) + 1;
        if (row == null) {
            row = new EmailTemplate();
            row.setKey(key);
        }
        row.setSubject(req.subject().trim());
        row.setHtmlBody(req.html());
        row.setTextBody(req.text());
        row.setUpdatedBy(actor);
        row.setUpdatedAt(Instant.now());
        row.setVersion(next);
        templates.saveAndFlush(row);
        record(row, EmailTemplateHistory.SAVED, actor);
        audit.record(actor, null, AuditAction.EMAIL_TEMPLATE_SAVED, "EMAIL_TEMPLATE", null, "key=" + key + ", version=" + next);
        overrides.invalidate(key);
        return view(entry, row);
    }

    /** Back to the built-in text. Idempotent: a template that was never edited just returns its default view. */
    @Transactional
    public EmailTemplateView reset(String key) {
        EmailTemplateCatalog.Entry entry = requireKey(key);
        long actor = lookup.context().userId();
        EmailTemplate row = templates.lockByKey(key).orElse(null);
        if (row != null) {
            int next = history.maxVersion(key) + 1;
            EmailTemplateHistory h = new EmailTemplateHistory();
            h.setTemplateKey(key);
            h.setVersion(next);
            h.setAction(EmailTemplateHistory.RESET);
            h.setSubject(row.getSubject());
            h.setHtmlBody(row.getHtmlBody());
            h.setTextBody(row.getTextBody());
            h.setChangedBy(actor);
            history.save(h);
            templates.delete(row);
            templates.flush();
            audit.record(actor, null, AuditAction.EMAIL_TEMPLATE_RESET, "EMAIL_TEMPLATE", null, "key=" + key + ", version=" + next);
        }
        overrides.invalidate(key);
        return view(entry, null);
    }

    /** Renders the given (possibly unsaved) text with sample data. Validation errors are returned like a save would return them. */
    @Transactional(readOnly = true)
    public EmailTemplatePreviewView preview(String key, EmailTemplateRequest req) {
        requireKey(key);
        EmailTemplates.Parts current = currentParts(key);
        EmailTemplateRequest effective = new EmailTemplateRequest(
                req == null || req.subject() == null ? current.subject() : req.subject(),
                req == null || req.html() == null ? current.html() : req.html(),
                req == null || req.text() == null ? current.text() : req.text(), null);
        validate(key, effective);
        EmailTemplates.Rendered r = engine.renderParts(new EmailTemplates.Parts(effective.subject().trim(), effective.html(), effective.text()), catalog.samples(key));
        return new EmailTemplatePreviewView(r.subject(), r.html(), r.text());
    }

    @Transactional(readOnly = true)
    public CursorPage<EmailTemplateHistoryView> history(String key, Long cursor, int limit) {
        requireKey(key);
        org.springframework.data.jpa.domain.Specification<EmailTemplateHistory> spec = (root, query, cb) -> cb.equal(root.get("templateKey"), key);
        List<EmailTemplateHistory> rows = CursorPaging.fetch(history, spec, cursor, limit);
        return CursorPaging.page(rows, limit, EmailTemplateHistory::getId, page -> page.stream().map(h ->
                new EmailTemplateHistoryView(h.getId(), h.getVersion(), h.getAction(), h.getSubject(), h.getHtmlBody(), h.getTextBody(), h.getChangedBy(), h.getChangedAt())).toList());
    }

    // ---------------------------------------------------------------- helpers

    private void validate(String key, EmailTemplateRequest req) {
        Set<String> allowed = catalog.allowed(key);
        Map<String, String> errors = EmailTemplateGuard.check(req.subject(), req.html(), req.text(), allowed);
        if (!errors.isEmpty()) throw new FieldValidationException(errors);
    }

    private EmailTemplates.Parts currentParts(String key) {
        return templates.findById(key).map(t -> new EmailTemplates.Parts(t.getSubject(), t.getHtmlBody(), t.getTextBody())).orElseGet(() -> engine.builtIn(key));
    }

    private void record(EmailTemplate row, String action, long actor) {
        EmailTemplateHistory h = new EmailTemplateHistory();
        h.setTemplateKey(row.getKey());
        h.setVersion(row.getVersion());
        h.setAction(action);
        h.setSubject(row.getSubject());
        h.setHtmlBody(row.getHtmlBody());
        h.setTextBody(row.getTextBody());
        h.setChangedBy(actor);
        history.save(h);
    }

    private EmailTemplateCatalog.Entry requireKey(String key) {
        EmailTemplateCatalog.Entry e = catalog.entry(key);
        if (e == null) throw new ApiException(HttpStatus.NOT_FOUND, "TEMPLATE_NOT_FOUND", "There is no email template with this key.");
        return e;
    }

    private EmailTemplateView view(EmailTemplateCatalog.Entry e, EmailTemplate saved) {
        EmailTemplates.Parts builtIn = engine.builtIn(e.key());
        List<EmailTemplateView.Placeholder> ph = catalog.placeholders(e.key()).stream()
                .map(p -> new EmailTemplateView.Placeholder(p.name(), p.description(), p.sample())).toList();
        return new EmailTemplateView(e.key(), e.label(), e.description(), e.critical(), saved != null, saved == null ? null : saved.getVersion(),
                saved == null ? builtIn.subject() : saved.getSubject(), saved == null ? builtIn.html() : saved.getHtmlBody(),
                saved == null ? builtIn.text() : saved.getTextBody(), builtIn.subject(), builtIn.html(), builtIn.text(), ph,
                saved == null ? null : saved.getUpdatedAt(), saved == null ? null : saved.getUpdatedBy());
    }
}
