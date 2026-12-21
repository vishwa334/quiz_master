package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.learning.LearningDtos.ItemView;
import com.project.quizmasterbackend.learning.LearningDtos.Request;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.DepartmentStatus;
import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.services.CategoryTreeService;
import com.project.quizmasterbackend.services.MediaService;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.QuizSlugs;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.QuizActor;
import com.project.quizmasterbackend.tenant.QuizActors;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The author side of learning content: create, edit, submit, publish, unpublish, archive, upload the PDF and the cover. Every call acts
 * as the caller's workspace (platform admin, creator, college admin or teacher) and can only reach what that person may manage: a
 * creator or teacher their own items, a college admin the whole college, the platform admin the platform's. Anything else is a 404.
 * Statuses move only as {@link LearningStatus} allows; PUBLIC creator content publishes through the admin's review (see
 * {@link LearningRules#needsReview}), everything else publishes directly. Every change is audited.
 */
@Service
public class LearningAuthorService {

    private final LearningItemRepository items;
    private final LearningNoteFileRepository noteFiles;
    private final LearningRevisions revisions;
    private final QuizActors actors;
    private final TenantLookup lookup;
    private final CategoryTreeService categories;
    private final DepartmentRepository departments;
    private final QuizRepository quizzes;
    private final MediaService media;
    private final MediaAssetRepository assets;
    private final LearningFiles files;
    private final LearningSettings settings;
    private final AuditService audit;
    private final LearningEmails emails;
    private final LearningStats stats;
    private final LearningViews views;
    private final UserRepository users;
    private final String siteBaseUrl;

    public LearningAuthorService(LearningItemRepository items, LearningNoteFileRepository noteFiles, LearningRevisions revisions, QuizActors actors,
                                 TenantLookup lookup, CategoryTreeService categories, DepartmentRepository departments, QuizRepository quizzes,
                                 MediaService media, MediaAssetRepository assets, LearningFiles files, LearningSettings settings, AuditService audit,
                                 LearningEmails emails, LearningStats stats, LearningViews views, UserRepository users,
                                 @Value("${app.public-base-url:http://localhost:3000}") String siteBaseUrl) {
        this.items = items;
        this.noteFiles = noteFiles;
        this.revisions = revisions;
        this.actors = actors;
        this.lookup = lookup;
        this.categories = categories;
        this.departments = departments;
        this.quizzes = quizzes;
        this.media = media;
        this.assets = assets;
        this.files = files;
        this.settings = settings;
        this.audit = audit;
        this.emails = emails;
        this.stats = stats;
        this.views = views;
        this.users = users;
        this.siteBaseUrl = siteBaseUrl;
    }

    // ---------------------------------------------------------------- read

    /** The items the caller manages, newest first. A teacher or creator sees their own, a college admin the college's, the platform admin the platform's. */
    @Transactional(readOnly = true)
    public CursorPage<ItemView> list(LearningKind kind, LearningStatus status, LearningVisibility visibility, String text, Long cursor, int limit) {
        QuizActor actor = actors.current();
        Specification<LearningItem> spec = (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("organisationId"), actor.organisationId()));
            if (!actor.manager()) p.add(cb.equal(root.get("authorUserId"), actor.userId()));
            if (kind != null) p.add(cb.equal(root.get("kind"), kind));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (visibility != null) p.add(cb.equal(root.get("visibility"), visibility));
            if (text != null && !text.isBlank()) p.add(SpecSupport.containsIgnoreCase(cb, root.get("title"), SpecSupport.containsPattern(text)));
            return cb.and(p.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        List<LearningItem> rows = CursorPaging.fetch(items, spec, cursor, limit);
        return CursorPaging.page(rows, limit, LearningItem::getId, page -> views.items(page, LearningViews.Perspective.AUTHOR, actor));
    }

    @Transactional(readOnly = true)
    public ItemView get(long id) {
        QuizActor actor = actors.current();
        return views.item(manage(id, actor), LearningViews.Perspective.AUTHOR, actor);
    }

    // ---------------------------------------------------------------- create, edit, delete

    @Transactional
    public ItemView create(Request r) {
        QuizActor actor = actors.current();
        TenantContext ctx = lookup.context();
        if (r == null || r.kind() == null) throw new FieldValidationException("kind", "Choose tutorial, blog or note");
        LearningItem i = new LearningItem();
        i.setKind(r.kind());
        i.setOwnerType(LearningRules.ownerType(actor));
        i.setOrganisationId(actor.organisationId());
        i.setAuthorUserId(actor.userId());
        Content c = content(r, r.kind());
        i.setTitle(c.title());
        i.setSummary(c.summary());
        i.setBodyHtml(c.body());
        i.setVideoUrl(c.video());
        i.setReadingMinutes(c.readingMinutes());
        i.setSlug(freeSlug(r.kind(), r.slug() != null && !r.slug().isBlank() ? LearningRules.slug(r.slug()) : null, c.title(), null));
        LearningVisibility visibility = r.visibility() == null ? LearningRules.defaultVisibility(actor) : r.visibility();
        i.setVisibility(requireAllowed(actor, visibility));
        applyClassification(i, r, actor, ctx);
        i.setStatus(LearningStatus.DRAFT);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_CREATED, "LEARNING_ITEM", i.getId(), i.getKind() + " \"" + i.getTitle() + "\"");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    @Transactional
    public ItemView update(long id, Request r) {
        QuizActor actor = actors.current();
        TenantContext ctx = lookup.context();
        LearningItem i = manage(id, actor);
        requireEditable(i);
        if (r == null) throw new FieldValidationException("title", "Give it a title");
        Content c = content(r, i.getKind());
        boolean live = i.getStatus() == LearningStatus.PUBLISHED;
        boolean reviewed = live && needsReview(i);

        // classification and links apply at once, even to a published item (visibility, departments and the link are checked like on create)
        if (r.visibility() != null && r.visibility() != i.getVisibility()) {
            requireAllowed(actor, r.visibility());
            if (live && r.visibility() == LearningVisibility.PUBLIC) {
                throw new ApiException(HttpStatus.CONFLICT, "REVIEW_REQUIRED", "Unpublish it first: public content is published through review.");
            }
            i.setVisibility(r.visibility());
        }
        applyClassification(i, r, actor, ctx);
        if (live && i.getVisibility() == LearningVisibility.DEPARTMENT && i.getDepartmentIds().isEmpty()) {
            throw new FieldValidationException("departmentIds", "Choose at least one department");
        }
        changeSlugIfAsked(i, r, c.title(), actor);

        if (reviewed) {
            LearningRevision rev = revisions.pending(i.getId()).orElse(null);
            boolean changes = !Objects.equals(c.title(), i.getTitle()) || !Objects.equals(c.summary(), i.getSummary())
                    || !Objects.equals(c.body(), i.getBodyHtml()) || !Objects.equals(c.video(), i.getVideoUrl());
            if (rev == null && changes) {
                rev = revisions.pendingFor(i, actor.userId());
                revisions.setContent(rev, c.title(), c.summary(), c.body(), c.video(), c.readingMinutes());
                audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_REVISION_SUBMITTED, "LEARNING_ITEM", i.getId(), "edit of the published version");
                emails.submitted(i, authorName(i), rev.getId());
            } else if (rev != null) {
                revisions.setContent(rev, c.title(), c.summary(), c.body(), c.video(), c.readingMinutes());
                if (LearningRevisions.sameAsLive(rev, i)) {
                    revisions.discard(rev, RevisionStatus.DISCARDED, actor.userId(), "Edited back to the live version");
                }
            }
        } else {
            i.setTitle(c.title());
            i.setSummary(c.summary());
            i.setBodyHtml(c.body());
            i.setVideoUrl(c.video());
            i.setReadingMinutes(c.readingMinutes());
            if (i.getStatus() == LearningStatus.REJECTED) i.moveTo(LearningStatus.DRAFT);
        }
        i.setUpdatedAt(Instant.now());
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_UPDATED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /** Only a draft that was never published can be deleted (anything else is archived, so old links and history stay). */
    @Transactional
    public void delete(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        if (i.getStatus() != LearningStatus.DRAFT || i.getPublishedAt() != null) {
            throw new ApiException(HttpStatus.CONFLICT, "ITEM_NOT_DELETABLE", "Only a draft that was never published can be deleted. Archive it instead.");
        }
        LearningNoteFile f = noteFiles.findById(i.getId()).orElse(null);
        Long cover = i.getCoverMediaId();
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_DELETED, "LEARNING_ITEM", i.getId(), i.getKind() + " \"" + i.getTitle() + "\"");
        items.delete(i);
        items.flush();
        if (f != null) files.deleteAfterCommit(f.getStorageKey(), f.getThumbnailMediaId());
        if (cover != null) assets.findById(cover).ifPresent(media::deleteAsset);
    }

    // ---------------------------------------------------------------- the PDF and the cover

    /** Uploads the PDF of a note, or replaces it (the counters stay). For a published public note a replacement waits for review like any edit. */
    @Transactional
    public ItemView uploadFile(long id, MultipartFile file) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        if (i.getKind() != LearningKind.NOTE) throw new ApiException(HttpStatus.CONFLICT, "NOT_A_NOTE", "Only a PDF note has a file.");
        requireEditable(i);
        LearningFiles.Stored stored = files.store(file, storageOwner(i));
        boolean reviewed = i.getStatus() == LearningStatus.PUBLISHED && needsReview(i);
        boolean replacing = noteFiles.existsById(i.getId());
        if (reviewed) {
            LearningRevision rev = revisions.pending(i.getId()).orElse(null);
            boolean fresh = rev == null;
            if (fresh) rev = revisions.pendingFor(i, actor.userId());
            revisions.setFile(rev, stored);
            if (fresh) {
                audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_REVISION_SUBMITTED, "LEARNING_ITEM", i.getId(), "replacement PDF");
                emails.submitted(i, authorName(i), rev.getId());
            }
        } else {
            revisions.replaceFile(i, stored);
            if (i.getStatus() == LearningStatus.REJECTED) i.moveTo(LearningStatus.DRAFT);
            i.setUpdatedAt(Instant.now());
        }
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), replacing ? AuditAction.LEARNING_FILE_REPLACED : AuditAction.LEARNING_FILE_UPLOADED,
                "LEARNING_ITEM", i.getId(), stored.sizeBytes() + " bytes, sha256 " + stored.sha256().substring(0, 12));
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /** Sets or replaces the cover image (PNG, JPEG or WebP, 2 MB). For a published public item the new cover waits for review. */
    @Transactional
    public ItemView setCover(long id, MultipartFile file) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        requireEditable(i);
        MediaAsset cover = media.storeLearningCover(file, storageOwner(i), i.getOwnerType() == LearningOwnerType.COLLEGE);
        boolean reviewed = i.getStatus() == LearningStatus.PUBLISHED && needsReview(i);
        if (reviewed) {
            LearningRevision rev = revisions.pending(i.getId()).orElse(null);
            boolean fresh = rev == null;
            if (fresh) rev = revisions.pendingFor(i, actor.userId());
            revisions.setCover(rev, cover);
            if (fresh) {
                audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_REVISION_SUBMITTED, "LEARNING_ITEM", i.getId(), "replacement cover");
                emails.submitted(i, authorName(i), rev.getId());
            }
        } else {
            Long old = i.getCoverMediaId();
            i.setCoverMediaId(cover.getId());
            if (old != null) assets.findById(old).ifPresent(media::deleteAsset);
            if (i.getStatus() == LearningStatus.REJECTED) i.moveTo(LearningStatus.DRAFT);
            i.setUpdatedAt(Instant.now());
        }
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_COVER_CHANGED, "LEARNING_ITEM", i.getId(), "media " + cover.getId());
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /**
     * Removes the cover image (a note then shows its first page again). For a published public item of a creator the removal waits for
     * review like any edit (the live cover stays until the admin approves); anywhere else it takes effect at once. 409 NO_COVER when
     * there is nothing to remove.
     */
    @Transactional
    public ItemView removeCover(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        requireEditable(i);
        boolean reviewed = i.getStatus() == LearningStatus.PUBLISHED && needsReview(i);
        LearningRevision rev = reviewed ? revisions.pending(i.getId()).orElse(null) : null;
        boolean pendingCover = rev != null && rev.getCoverMediaId() != null;
        boolean pendingRemoval = rev != null && rev.isRemoveCover();
        if (i.getCoverMediaId() == null && !pendingCover) {
            throw new ApiException(HttpStatus.CONFLICT, "NO_COVER", "This item has no cover image to remove.");
        }
        if (reviewed) {
            if (i.getCoverMediaId() == null) {
                // only a replacement cover is waiting: dropping it leaves the live item as it is
                revisions.setCover(rev, null);
                if (LearningRevisions.sameAsLive(rev, i)) revisions.discard(rev, RevisionStatus.DISCARDED, actor.userId(), "Cover dropped");
            } else if (!pendingRemoval) {
                boolean fresh = rev == null;
                if (fresh) rev = revisions.pendingFor(i, actor.userId());
                revisions.markCoverRemoval(rev);
                if (fresh) {
                    audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_REVISION_SUBMITTED, "LEARNING_ITEM", i.getId(), "cover removal");
                    emails.submitted(i, authorName(i), rev.getId());
                }
            }
        } else {
            Long old = i.getCoverMediaId();
            i.setCoverMediaId(null);
            if (old != null) assets.findById(old).ifPresent(media::deleteAsset);
            if (i.getStatus() == LearningStatus.REJECTED) i.moveTo(LearningStatus.DRAFT);
            i.setUpdatedAt(Instant.now());
        }
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_COVER_REMOVED, "LEARNING_ITEM", i.getId(), reviewed ? "waiting for review" : "removed");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    // ---------------------------------------------------------------- status moves

    /** Public creator content goes to the admin's review queue; anything that needs no review is published at once. */
    @Transactional
    public ItemView submit(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        if (!needsReview(i)) return publishNow(i, actor);
        requireOneOf(i, LearningStatus.DRAFT, LearningStatus.UNPUBLISHED);
        requireReady(i);
        i.moveTo(LearningStatus.IN_REVIEW);
        i.setSubmittedAt(Instant.now());
        i.setReviewNote(null);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_SUBMITTED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        emails.submitted(i, authorName(i), null);
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /** Publishes content that needs no review (the platform's own, college and department content, or anything while review is switched off). */
    @Transactional
    public ItemView publish(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        if (needsReview(i)) {
            throw new ApiException(HttpStatus.CONFLICT, "REVIEW_REQUIRED", "Public content is published after the admin's review. Submit it for review.");
        }
        return publishNow(i, actor);
    }

    private ItemView publishNow(LearningItem i, QuizActor actor) {
        requireOneOf(i, LearningStatus.DRAFT, LearningStatus.UNPUBLISHED);
        requireReady(i);
        i.moveTo(LearningStatus.PUBLISHED);
        i.setReviewNote(null);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_PUBLISHED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    @Transactional
    public ItemView unpublish(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        requireOneOf(i, LearningStatus.PUBLISHED);
        mergePending(i, actor.userId());
        i.moveTo(LearningStatus.UNPUBLISHED);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_UNPUBLISHED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    @Transactional
    public ItemView archive(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        if (i.getStatus() == LearningStatus.TAKEN_DOWN) {
            throw new ApiException(HttpStatus.CONFLICT, "TAKEN_DOWN", "This item was taken down by the platform admin.");
        }
        if (i.getStatus() == LearningStatus.PUBLISHED) mergePending(i, actor.userId());
        i.moveTo(LearningStatus.ARCHIVED);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_ARCHIVED, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /** ARCHIVED to DRAFT. */
    @Transactional
    public ItemView unarchive(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        requireOneOf(i, LearningStatus.ARCHIVED);
        i.moveTo(LearningStatus.DRAFT);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_RESTORED_FROM_ARCHIVE, "LEARNING_ITEM", i.getId(), "\"" + i.getTitle() + "\"");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /** Back to draft: withdraws a submission that is in review, reopens a rejected item, or turns an unpublished one into a draft. */
    @Transactional
    public ItemView toDraft(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        requireOneOf(i, LearningStatus.IN_REVIEW, LearningStatus.REJECTED, LearningStatus.UNPUBLISHED);
        LearningStatus before = i.getStatus();
        i.moveTo(LearningStatus.DRAFT);
        i = items.saveAndFlush(i);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_WITHDRAWN, "LEARNING_ITEM", i.getId(), before + " -> DRAFT");
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    /** The author withdraws the pending edit of a published item; the live version is untouched. */
    @Transactional
    public ItemView discardRevision(long id) {
        QuizActor actor = actors.current();
        LearningItem i = manage(id, actor);
        LearningRevision rev = revisions.pending(i.getId())
                .orElseThrow(() -> new ApiException(HttpStatus.CONFLICT, "NO_PENDING_REVISION", "There is no pending edit."));
        revisions.discard(rev, RevisionStatus.DISCARDED, actor.userId(), "Withdrawn by the author");
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_REVISION_DISCARDED, "LEARNING_ITEM", i.getId(), "revision " + rev.getId());
        return views.item(i, LearningViews.Perspective.AUTHOR, actor);
    }

    // ---------------------------------------------------------------- helpers

    private LearningItem manage(long id, QuizActor actor) {
        return items.findById(id).filter(x -> x.getOrganisationId() == actor.organisationId() && actor.canEdit(x.getAuthorUserId()))
                .orElseThrow(() -> new NotFoundException("Learning item", id));
    }

    private boolean needsReview(LearningItem i) {
        return LearningRules.needsReview(i.getOwnerType(), i.getVisibility(), settings.requireReviewForPublic());
    }

    private static String describe(LearningStatus s) {
        return s.name().toLowerCase().replace('_', ' ');
    }

    private void requireOneOf(LearningItem i, LearningStatus... allowed) {
        for (LearningStatus s : allowed) if (i.getStatus() == s) return;
        throw new ApiException(HttpStatus.CONFLICT, "INVALID_STATUS", "This item is " + describe(i.getStatus()) + "; that action is not available now.");
    }

    private void requireEditable(LearningItem i) {
        if (!i.getStatus().editable()) {
            throw new ApiException(HttpStatus.CONFLICT, "ITEM_NOT_EDITABLE", i.getStatus() == LearningStatus.IN_REVIEW
                    ? "This item is waiting for review. Move it back to draft to change it."
                    : "This item is " + describe(i.getStatus()) + " and cannot be changed.");
        }
    }

    /** Moves the pending edit into the item when the item stops being published, so nothing the author wrote is lost. */
    private void mergePending(LearningItem i, long userId) {
        revisions.pending(i.getId()).ifPresent(rev ->
                revisions.apply(i, rev, RevisionStatus.MERGED, userId, "The item was taken off the public pages; the edit is now part of it"));
    }

    /** What must be true before something is published or sent to review. */
    private void requireReady(LearningItem i) {
        if (i.getKind().hasBody() && (i.getBodyHtml() == null || RichText.text(i.getBodyHtml()).isBlank())) {
            throw new FieldValidationException("bodyHtml", "Write the " + i.getKind().word() + " before publishing it");
        }
        if (i.getKind() == LearningKind.NOTE && !noteFiles.existsById(i.getId())) {
            throw new FieldValidationException("file", "Upload the PDF before publishing the note");
        }
        if (i.getVisibility() == LearningVisibility.DEPARTMENT && i.getDepartmentIds().isEmpty()) {
            throw new FieldValidationException("departmentIds", "Choose at least one department");
        }
    }

    private LearningVisibility requireAllowed(QuizActor actor, LearningVisibility v) {
        if (!LearningRules.allowedVisibility(actor).contains(v)) {
            throw new FieldValidationException("visibility", "You cannot use " + v.name().toLowerCase() + " visibility here");
        }
        return v;
    }

    /** Owner organisation of generated images: the platform's go to the shared library (no owner). */
    private Long storageOwner(LearningItem i) {
        return i.getOwnerType() == LearningOwnerType.PLATFORM ? null : i.getOrganisationId();
    }

    private String authorName(LearningItem i) {
        return users.findById(i.getAuthorUserId()).map(LearningViews::personName).orElse("An author");
    }

    private record Content(String title, String summary, String body, String video, Integer readingMinutes) {
    }

    private Content content(Request r, LearningKind kind) {
        String title = LearningRules.title(r.title());
        String summary = LearningRules.summary(r.summary());
        String body = null;
        String video = null;
        Integer minutes = null;
        if (kind.hasBody()) {
            if (r.bodyHtml() != null && r.bodyHtml().length() > RichText.MAX_CHARS * 2) {
                throw new FieldValidationException("bodyHtml", "The text is too long");
            }
            body = RichText.clean(r.bodyHtml(), siteBaseUrl);
            if (body.length() > RichText.MAX_CHARS) throw new FieldValidationException("bodyHtml", "The text is too long");
            if (body.isBlank()) body = null;
            video = LearningRules.videoUrl(r.videoUrl());
            minutes = RichText.readingMinutes(body);
        }
        return new Content(title, summary, body, video, minutes);
    }

    /** Category, tags, difficulty, departments and related quizzes (applied at once, even to a published item). */
    private void applyClassification(LearningItem i, Request r, QuizActor actor, TenantContext ctx) {
        categories.requireActive(r.categoryId());
        i.setCategoryId(r.categoryId());
        i.setTags(LearningRules.tags(r.tags()));
        i.setDifficulty(i.getKind() == LearningKind.TUTORIAL ? r.difficulty() : null);
        if (i.getVisibility() == LearningVisibility.DEPARTMENT) {
            if (r.departmentIds() != null) setDepartments(i, r.departmentIds(), actor, ctx);
        } else {
            i.getDepartmentIds().clear();
        }
        if (r.quizIds() != null) setQuizzes(i, r.quizIds());
    }

    private void setDepartments(LearningItem i, List<Long> requested, QuizActor actor, TenantContext ctx) {
        Set<Long> ids = new LinkedHashSet<>(requested);
        if (ids.size() > LearningRules.MAX_DEPARTMENTS) throw new FieldValidationException("departmentIds", "Too many departments");
        List<Department> found = ids.isEmpty() ? List.of() : departments.findByIdInAndOrganisationId(ids, actor.organisationId());
        if (found.size() != ids.size() || found.stream().anyMatch(d -> d.getStatus() != DepartmentStatus.ACTIVE)) {
            throw new FieldValidationException("departmentIds", "Choose departments of your college");
        }
        if (!actor.manager() && !ctx.teacherDepartmentIds().containsAll(ids)) {
            throw new FieldValidationException("departmentIds", "You can only choose your own departments");
        }
        i.getDepartmentIds().retainAll(ids);
        i.getDepartmentIds().addAll(ids);
    }

    /** Related quizzes: published, and open to the same audience (public quizzes, or the college's own college-wide quizzes for college content). */
    private void setQuizzes(LearningItem i, List<Long> requested) {
        Set<Long> ids = new LinkedHashSet<>(requested);
        if (ids.size() > LearningRules.MAX_RELATED_QUIZZES) {
            throw new FieldValidationException("quizIds", "At most " + LearningRules.MAX_RELATED_QUIZZES + " related quizzes");
        }
        List<Quiz> found = ids.isEmpty() ? List.of() : quizzes.findAllById(ids);
        if (found.size() != ids.size()) throw new FieldValidationException("quizIds", "One of the quizzes does not exist");
        boolean college = i.getOwnerType() == LearningOwnerType.COLLEGE;
        for (Quiz q : found) {
            boolean publicQuiz = q.getStatus() == QuizStatus.PUBLISHED && q.getVisibility() == QuizVisibility.PUBLIC && q.getPublicSlug() != null;
            boolean collegeQuiz = college && q.getStatus() == QuizStatus.PUBLISHED && q.getVisibility() == QuizVisibility.ORGANISATION
                    && Objects.equals(q.getOwnerOrganisationId(), i.getOrganisationId());
            if (!publicQuiz && !collegeQuiz) {
                throw new FieldValidationException("quizIds", "\"" + q.getTitle() + "\" is not open to the same readers (use a published public quiz"
                        + (college ? " or a published college quiz" : "") + ")");
            }
        }
        i.getQuizIds().retainAll(ids);
        i.getQuizIds().addAll(ids);
    }

    /** A free link: the requested one, or the title's base link with -2, -3 ... until it is free. Old links of other items count as taken. */
    private String freeSlug(LearningKind kind, String requested, String title, Long ownId) {
        if (requested != null) {
            if (taken(kind, requested, ownId)) throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "This link is already taken");
            return requested;
        }
        return QuizSlugs.unique(title, kind.word(), s -> taken(kind, s, ownId));
    }

    private boolean taken(LearningKind kind, String slug, Long ownId) {
        boolean live = ownId == null ? items.existsByKindAndSlug(kind, slug) : items.existsByKindAndSlugAndIdNot(kind, slug, ownId);
        return live || stats.oldSlugOfAnother(kind, slug, ownId);
    }

    /**
     * An explicit new link, or (for an item that was never published, whose link nobody has seen yet) a link that follows a changed title.
     * The old link of a published item is kept as a redirect.
     */
    private void changeSlugIfAsked(LearningItem i, Request r, String newTitle, QuizActor actor) {
        String old = i.getSlug();
        String target = null;
        if (r.slug() != null && !r.slug().isBlank()) {
            String s = LearningRules.slug(r.slug());
            if (!s.equals(old)) target = freeSlug(i.getKind(), s, null, i.getId());
        } else if (i.getPublishedAt() == null && !Objects.equals(newTitle, i.getTitle()) && followsTitle(old, i.getTitle(), i.getKind())) {
            String s = QuizSlugs.unique(newTitle, i.getKind().word(), x -> taken(i.getKind(), x, i.getId()));
            if (!s.equals(old)) target = s;
        }
        if (target == null) return;
        if (i.getPublishedAt() != null) stats.rememberSlug(i.getKind(), old, i.getId());
        stats.forgetSlug(i.getKind(), target); // taking back one of the item's own old links
        i.setSlug(target);
        audit.record(actor.userId(), actor.organisationId(), AuditAction.LEARNING_SLUG_CHANGED, "LEARNING_ITEM", i.getId(), "from=" + old + " to=" + target);
    }

    /** True when the link is the one the old title would have produced (so it was never customised). */
    static boolean followsTitle(String slug, String title, LearningKind kind) {
        String base = QuizSlugs.base(title, kind.word());
        return slug.equals(base) || slug.matches(java.util.regex.Pattern.quote(base) + "-\\d+");
    }
}
