package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.learning.LearningDtos.ItemView;
import com.project.quizmasterbackend.learning.LearningDtos.ReviewPage;
import com.project.quizmasterbackend.learning.LearningDtos.ReviewRow;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The platform admin's side: the review queue (new submissions and edits of published items, oldest first), approve, reject with a reason,
 * take down with a reason, restore, and the list of every item. Approving a new item publishes it; approving an edit replaces the live
 * version. Rejecting an edit leaves the live version as it is. Every decision is audited and emailed to the author (once).
 */
@Service
public class LearningReviewService {

    static final int MAX_REASON = 500;

    private final LearningItemRepository items;
    private final LearningRevisions revisions;
    private final LearningViews views;
    private final LearningEmails emails;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final NamedParameterJdbcTemplate jdbc;

    public LearningReviewService(LearningItemRepository items, LearningRevisions revisions, LearningViews views, LearningEmails emails,
                                 AuditService audit, TenantLookup lookup, NamedParameterJdbcTemplate jdbc) {
        this.items = items;
        this.revisions = revisions;
        this.views = views;
        this.emails = emails;
        this.audit = audit;
        this.lookup = lookup;
        this.jdbc = jdbc;
    }

    // ---------------------------------------------------------------- queue and lists

    private record QueueRow(long itemId, Long revisionId, Instant submittedAt) {
    }

    /**
     * Submissions waiting for a decision, oldest first. Keyset paging on (submitted_at, item id); the cursor is opaque ("{micros}.{itemId}").
     * A new submission is an IN_REVIEW item; an edit is a PENDING revision of an item that is still PUBLISHED.
     */
    @Transactional(readOnly = true)
    public ReviewPage queue(String cursor, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource("limit", limit + 1);
        String cursorSql = "";
        if (cursor != null) {
            String[] c = cursor.split("\\.");
            long micros;
            long id;
            try {
                if (c.length != 2) throw new IllegalArgumentException("bad cursor");
                micros = Long.parseLong(c[0]);
                id = Long.parseLong(c[1]);
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("bad cursor");
            }
            cursorSql = " WHERE (q.at, q.item_id) > (:cursorAt, :cursorId)";
            params.addValue("cursorAt", OffsetDateTime.ofInstant(Instant.EPOCH.plus(Duration.ofNanos(micros * 1000)), ZoneOffset.UTC));
            params.addValue("cursorId", id);
        }
        String sql = "SELECT q.item_id, q.revision_id, q.at FROM ("
                + " SELECT i.id AS item_id, NULL::bigint AS revision_id, COALESCE(i.submitted_at, i.updated_at) AS at FROM learning_item i WHERE i.status = 'IN_REVIEW'"
                + " UNION ALL"
                + " SELECT r.item_id, r.id, r.submitted_at FROM learning_item_revision r JOIN learning_item i ON i.id = r.item_id"
                + "  WHERE r.status = 'PENDING' AND i.status = 'PUBLISHED') q" + cursorSql
                + " ORDER BY q.at, q.item_id LIMIT :limit";
        List<QueueRow> rows = new ArrayList<>(jdbc.query(sql, params, (rs, n) -> {
            long item = rs.getLong(1);
            long rev = rs.getLong(2);
            Long revision = rs.wasNull() ? null : rev;
            return new QueueRow(item, revision, rs.getTimestamp(3).toInstant());
        }));
        boolean more = rows.size() > limit;
        if (more) rows = rows.subList(0, limit);
        String next = more ? micros(rows.get(rows.size() - 1).submittedAt()) + "." + rows.get(rows.size() - 1).itemId() : null;
        List<LearningItem> loaded = items.findByIdIn(rows.stream().map(QueueRow::itemId).toList());
        Map<Long, LearningItem> byId = new java.util.HashMap<>();
        loaded.forEach(i -> byId.put(i.getId(), i));
        Map<Long, String[]> names = views.ownerAndAuthorNames(loaded);
        List<ReviewRow> out = new ArrayList<>();
        for (QueueRow r : rows) {
            LearningItem i = byId.get(r.itemId());
            if (i == null) continue;
            String[] n = names.get(i.getId());
            LearningRevision rev = r.revisionId() == null ? null : revisions.pending(i.getId()).orElse(null);
            out.add(new ReviewRow(i.getId(), r.revisionId(), r.revisionId() == null ? "NEW" : "REVISION", i.getKind(),
                    rev != null ? rev.getTitle() : i.getTitle(), n[0], n[1], i.getVisibility(), r.submittedAt()));
        }
        return new ReviewPage(out, next);
    }

    private static long micros(Instant t) {
        return t.getEpochSecond() * 1_000_000L + t.getNano() / 1000;
    }

    /** Every item of every owner, newest first, with the admin's filters. */
    @Transactional(readOnly = true)
    public CursorPage<ItemView> list(LearningKind kind, LearningStatus status, LearningVisibility visibility, LearningOwnerType ownerType,
                                     Long organisationId, String text, Long cursor, int limit) {
        Specification<LearningItem> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> p = new ArrayList<>();
            if (kind != null) p.add(cb.equal(root.get("kind"), kind));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (visibility != null) p.add(cb.equal(root.get("visibility"), visibility));
            if (ownerType != null) p.add(cb.equal(root.get("ownerType"), ownerType));
            if (organisationId != null) p.add(cb.equal(root.get("organisationId"), organisationId));
            if (text != null && !text.isBlank()) p.add(SpecSupport.containsIgnoreCase(cb, root.get("title"), SpecSupport.containsPattern(text)));
            return cb.and(p.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        List<LearningItem> rows = CursorPaging.fetch(items, spec, cursor, limit);
        return CursorPaging.page(rows, limit, LearningItem::getId, page -> views.items(page, LearningViews.Perspective.ADMIN, null));
    }

    @Transactional(readOnly = true)
    public ItemView get(long id) {
        return views.item(find(id), LearningViews.Perspective.ADMIN, null);
    }

    // ---------------------------------------------------------------- decisions

    /** Publishes an item that is in review, or replaces the live version with its pending edit. */
    @Transactional
    public ItemView approve(long id) {
        long admin = lookup.context().userId();
        LearningItem i = find(id);
        String event = Long.toString(System.currentTimeMillis());
        if (i.getStatus() == LearningStatus.IN_REVIEW) {
            i.moveTo(LearningStatus.PUBLISHED);
            i.setReviewNote(null);
            i = items.saveAndFlush(i);
            audit.record(admin, null, AuditAction.LEARNING_APPROVED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        } else {
            LearningRevision rev = pendingOf(i);
            revisions.apply(i, rev, RevisionStatus.APPROVED, admin, null);
            i = items.saveAndFlush(i);
            audit.record(admin, null, AuditAction.LEARNING_REVISION_APPROVED, "LEARNING_ITEM", i.getId(), "revision " + rev.getId());
            event = "rev-" + rev.getId();
        }
        emails.approved(i, event);
        return views.item(i, LearningViews.Perspective.ADMIN, null);
    }

    /** Turns an item in review down (it goes to REJECTED with the reason), or turns an edit of a published item down (the live version stays). */
    @Transactional
    public ItemView reject(long id, String reason) {
        String why = requireReason(reason);
        long admin = lookup.context().userId();
        LearningItem i = find(id);
        String event = Long.toString(System.currentTimeMillis());
        if (i.getStatus() == LearningStatus.IN_REVIEW) {
            i.moveTo(LearningStatus.REJECTED);
            i.setReviewNote(why);
            i = items.saveAndFlush(i);
            audit.record(admin, null, AuditAction.LEARNING_REJECTED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\": " + why);
        } else {
            LearningRevision rev = pendingOf(i);
            revisions.discard(rev, RevisionStatus.REJECTED, admin, why);
            audit.record(admin, null, AuditAction.LEARNING_REVISION_REJECTED, "LEARNING_ITEM", i.getId(), "revision " + rev.getId() + ": " + why);
            event = "rev-" + rev.getId();
        }
        emails.rejected(i, why, event);
        return views.item(i, LearningViews.Perspective.ADMIN, null);
    }

    /** Hides any item from readers at once, with a reason the author is told. */
    @Transactional
    public ItemView takeDown(long id, String reason) {
        String why = requireReason(reason);
        long admin = lookup.context().userId();
        LearningItem i = find(id);
        if (!i.getStatus().canBeTakenDown()) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS", "This item is " + i.getStatus().name().toLowerCase().replace('_', ' ') + " and cannot be taken down.");
        }
        i.setStatusBeforeTakedown(i.getStatus());
        i.setTakenDownReason(why);
        i.setStatusUnchecked(LearningStatus.TAKEN_DOWN);
        i = items.saveAndFlush(i);
        audit.record(admin, null, AuditAction.LEARNING_TAKEN_DOWN, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\": " + why);
        emails.takenDown(i, why, Long.toString(System.currentTimeMillis()));
        return views.item(i, LearningViews.Perspective.ADMIN, null);
    }

    /** Puts a taken-down item back to the status it had before. */
    @Transactional
    public ItemView restore(long id) {
        long admin = lookup.context().userId();
        LearningItem i = find(id);
        if (i.getStatus() != LearningStatus.TAKEN_DOWN) {
            throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS", "Only a taken-down item can be restored.");
        }
        LearningStatus back = i.getStatusBeforeTakedown() == null ? LearningStatus.DRAFT : i.getStatusBeforeTakedown();
        i.setStatusUnchecked(back);
        i.setTakenDownReason(null);
        i.setStatusBeforeTakedown(null);
        i = items.saveAndFlush(i);
        audit.record(admin, null, AuditAction.LEARNING_RESTORED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\" back to " + back);
        return views.item(i, LearningViews.Perspective.ADMIN, null);
    }

    // ---------------------------------------------------------------- helpers

    private LearningItem find(long id) {
        return items.findById(id).orElseThrow(() -> new NotFoundException("Learning item", id));
    }

    private LearningRevision pendingOf(LearningItem i) {
        if (i.getStatus() != LearningStatus.PUBLISHED) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_IN_REVIEW", "This item is not waiting for a decision.");
        }
        return revisions.pending(i.getId()).orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NOT_IN_REVIEW", "This item is not waiting for a decision."));
    }

    static String requireReason(String reason) {
        String r = reason == null ? "" : reason.replaceAll("[\\r\\n]+", " ").trim();
        if (r.isEmpty()) throw new FieldValidationException("reason", "Give a reason");
        if (r.length() > MAX_REASON) throw new FieldValidationException("reason", "The reason can have at most " + MAX_REASON + " characters");
        return r;
    }
}
