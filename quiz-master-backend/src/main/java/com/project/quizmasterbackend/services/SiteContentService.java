package com.project.quizmasterbackend.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.dto.PublicSitePage;
import com.project.quizmasterbackend.dto.SiteHistoryView;
import com.project.quizmasterbackend.dto.SitePageView;
import com.project.quizmasterbackend.dto.SiteSectionView;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.SiteContent;
import com.project.quizmasterbackend.models.SiteContentHistory;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.repository.SiteContentHistoryRepository;
import com.project.quizmasterbackend.repository.SiteContentRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SiteContentSchema;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Editable public site content. Each section has a draft (what admins edit) and a published copy (what the public site
 * shows). Publishing copies draft to published, bumps the version and keeps the old version in the history;
 * restoring copies a history version back into the draft only.
 * <p>
 * Workflow states per section: DRAFT_ONLY (never published) -> PUBLISHED (draft equals published) <-> EDITED (draft differs).
 * Admins (platform ADMIN) may move it: save (any state -> EDITED), publish (-> PUBLISHED), restore (-> EDITED).
 */
@Service
public class SiteContentService {

    private final SiteContentRepository contents;
    private final SiteContentHistoryRepository history;
    private final MediaAssetRepository media;
    private final UserRepository users;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final ObjectMapper json;

    public SiteContentService(SiteContentRepository contents, SiteContentHistoryRepository history,
                              MediaAssetRepository media, UserRepository users, AuditService audit,
                              TenantLookup lookup, ObjectMapper json) {
        this.contents = contents;
        this.history = history;
        this.media = media;
        this.users = users;
        this.audit = audit;
        this.lookup = lookup;
        this.json = json;
    }

    // ------------------------------------------------------------------ public

    /** Published content only; sections that were never published are left out. Unknown page: 404. */
    @Transactional(readOnly = true)
    public PublicSitePage publicPage(String page) {
        requirePage(page);
        Map<String, SiteContent> rows = bySection(page);
        Map<String, JsonNode> sections = new LinkedHashMap<>();
        for (String name : SiteContentSchema.sections(page)) {
            SiteContent row = rows.get(name);
            if (row != null && row.getPublishedJson() != null) sections.put(name, parse(row.getPublishedJson()));
        }
        return new PublicSitePage(page, sections);
    }

    // ------------------------------------------------------------------ admin

    @Transactional(readOnly = true)
    public SitePageView adminPage(String page) {
        requirePage(page);
        Map<String, SiteContent> rows = bySection(page);
        Map<Long, String> names = usernames(rows.values().stream()
                .flatMap(r -> java.util.stream.Stream.of(r.getUpdatedBy(), r.getPublishedBy())).toList());
        List<SiteSectionView> sections = SiteContentSchema.sections(page).stream()
                .filter(rows::containsKey)
                .map(s -> view(rows.get(s), names))
                .toList();
        return new SitePageView(page, sections);
    }

    /** Validates and stores the draft. The public site does not change until the section is published. */
    @Transactional
    public SiteSectionView saveDraft(String page, String section, JsonNode content) {
        requireSection(page, section);
        var errors = SiteContentSchema.validate(page, section, content, media::existsByStorageKey);
        if (!errors.isEmpty()) throw new FieldValidationException(errors);
        long actor = lookup.context().userId();
        SiteContent row = contents.lockByPageAndSection(page, section).orElseGet(() -> {
            SiteContent created = new SiteContent();
            created.setPage(page);
            created.setSection(section);
            created.setDraftJson("{}");
            return created;
        });
        row.setDraftJson(content.toString());
        row.setUpdatedAt(Instant.now());
        row.setUpdatedBy(actor);
        row = contents.save(row);
        audit.record(actor, null, AuditAction.SITE_CONTENT_SAVED, "SITE_CONTENT", row.getId(), page + "/" + section);
        return view(row);
    }

    /** Draft becomes the published content as the next version; the version is kept in the history. */
    @Transactional
    public SiteSectionView publish(String page, String section) {
        requireSection(page, section);
        long actor = lookup.context().userId();
        SiteContent row = lock(page, section);
        int version = row.getPublishedVersion() + 1;
        Instant now = Instant.now();
        row.setPublishedJson(row.getDraftJson());
        row.setPublishedVersion(version);
        row.setPublishedAt(now);
        row.setPublishedBy(actor);
        SiteContentHistory h = new SiteContentHistory();
        h.setSiteContentId(row.getId());
        h.setVersion(version);
        h.setContentJson(row.getDraftJson());
        h.setPublishedAt(now);
        h.setPublishedBy(actor);
        history.save(h);
        audit.record(actor, null, AuditAction.SITE_CONTENT_PUBLISHED, "SITE_CONTENT", row.getId(),
                page + "/" + section + " v" + version);
        return view(row);
    }

    /** Newest version first, cursor = history id. */
    @Transactional(readOnly = true)
    public CursorPage<SiteHistoryView> history(String page, String section, Long cursor, int limit) {
        requireSection(page, section);
        SiteContent row = contents.findByPageAndSection(page, section)
                .orElseThrow(() -> new NotFoundException("Site content", page + "/" + section));
        var spec = (org.springframework.data.jpa.domain.Specification<SiteContentHistory>)
                (root, query, cb) -> cb.equal(root.get("siteContentId"), row.getId());
        List<SiteContentHistory> fetched = CursorPaging.fetch(history, spec, cursor, limit);
        return CursorPaging.page(fetched, limit, SiteContentHistory::getId, rows -> {
            Map<Long, String> names = usernames(rows.stream().map(SiteContentHistory::getPublishedBy).toList());
            return rows.stream().map(h -> new SiteHistoryView(h.getVersion(), parse(h.getContentJson()),
                    h.getPublishedAt(), name(names, h.getPublishedBy()))).toList();
        });
    }

    /** Copies a published version into the draft. The public site does not change until it is published again. */
    @Transactional
    public SiteSectionView restore(String page, String section, int version) {
        requireSection(page, section);
        long actor = lookup.context().userId();
        SiteContent row = lock(page, section);
        SiteContentHistory h = history.findBySiteContentIdAndVersion(row.getId(), version)
                .orElseThrow(() -> new NotFoundException("Version", version));
        row.setDraftJson(h.getContentJson());
        row.setUpdatedAt(Instant.now());
        row.setUpdatedBy(actor);
        audit.record(actor, null, AuditAction.SITE_CONTENT_RESTORED, "SITE_CONTENT", row.getId(),
                page + "/" + section + " v" + version);
        return view(row);
    }

    // ------------------------------------------------------------------ helpers

    private SiteContent lock(String page, String section) {
        return contents.lockByPageAndSection(page, section)
                .orElseThrow(() -> new NotFoundException("Site content", page + "/" + section));
    }

    private Map<String, SiteContent> bySection(String page) {
        Map<String, SiteContent> m = new HashMap<>();
        for (SiteContent c : contents.findByPage(page)) m.put(c.getSection(), c);
        return m;
    }

    private SiteSectionView view(SiteContent row) {
        return view(row, usernames(java.util.Arrays.asList(row.getUpdatedBy(), row.getPublishedBy())));
    }

    private SiteSectionView view(SiteContent row, Map<Long, String> names) {
        JsonNode draft = parse(row.getDraftJson());
        JsonNode published = row.getPublishedJson() == null ? null : parse(row.getPublishedJson());
        boolean changed = published == null || !published.equals(draft);
        return new SiteSectionView(row.getPage(), row.getSection(), draft, published, row.getPublishedVersion(), changed,
                row.getUpdatedAt(), name(names, row.getUpdatedBy()), row.getPublishedAt(), name(names, row.getPublishedBy()));
    }

    private Map<Long, String> usernames(List<Long> ids) {
        Set<Long> set = new HashSet<>();
        for (Long id : ids) if (id != null) set.add(id);
        Map<Long, String> m = new HashMap<>();
        if (!set.isEmpty()) for (User u : users.findAllById(set)) m.put(u.getUserId(), u.getUsername());
        return m;
    }

    private static String name(Map<Long, String> names, Long id) {
        return id == null ? null : names.get(id);
    }

    private JsonNode parse(String text) {
        try {
            return json.readTree(text);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored site content is not valid JSON", e);
        }
    }

    private static void requirePage(String page) {
        if (!SiteContentSchema.hasPage(page)) throw new NotFoundException("Page", page);
    }

    private static void requireSection(String page, String section) {
        if (!SiteContentSchema.hasSection(page, section)) throw new NotFoundException("Section", page + "/" + section);
    }
}
