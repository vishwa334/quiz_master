package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.learning.LearningDtos.*;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CreatorProfile;
import com.project.quizmasterbackend.models.Department;
import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.CreatorProfileRepository;
import com.project.quizmasterbackend.repository.DepartmentRepository;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.tenant.QuizActor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Turns learning items into the shapes the APIs return. Everything a page shows (owners, authors, categories, covers, files, revisions,
 * quizzes) is loaded with one query each for the whole page, never one per item. Call inside a transaction.
 */
@Component
public class LearningViews {

    /** Who the view is for: the author side shows author actions, the admin side the review actions. */
    public enum Perspective {
        AUTHOR, ADMIN
    }

    private final OrganisationRepository organisations;
    private final CreatorProfileRepository profiles;
    private final UserRepository users;
    private final CategoryRepository categories;
    private final DepartmentRepository departments;
    private final MediaAssetRepository assets;
    private final QuizRepository quizzes;
    private final LearningNoteFileRepository files;
    private final LearningRevisionRepository revisions;
    private final LearningSettings settings;
    private final String baseUrl;

    public LearningViews(OrganisationRepository organisations, CreatorProfileRepository profiles, UserRepository users,
                         CategoryRepository categories, DepartmentRepository departments, MediaAssetRepository assets, QuizRepository quizzes,
                         LearningNoteFileRepository files, LearningRevisionRepository revisions, LearningSettings settings,
                         @Value("${app.public-base-url:http://localhost:3000}") String baseUrl) {
        this.organisations = organisations;
        this.profiles = profiles;
        this.users = users;
        this.categories = categories;
        this.departments = departments;
        this.assets = assets;
        this.quizzes = quizzes;
        this.files = files;
        this.revisions = revisions;
        this.settings = settings;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    public static String path(LearningItem i) {
        return "/learn/" + i.getKind().word() + "/" + i.getSlug();
    }

    public String shareUrl(LearningItem i) {
        return baseUrl + path(i);
    }

    // ---------------------------------------------------------------- batch context

    /** Everything one page of items needs, loaded in a few queries. */
    private final class Context {
        final Map<Long, Organisation> orgs = new HashMap<>();
        final Map<Long, CreatorProfile> creators = new HashMap<>();
        final Map<Long, User> authors = new HashMap<>();
        final Map<Long, Category> cats = new HashMap<>();
        final Map<Long, MediaAsset> media = new HashMap<>();
        final Map<Long, LearningNoteFile> noteFiles = new HashMap<>();
        final Map<Long, LearningRevision> pending = new HashMap<>();
        final Map<Long, Department> depts = new HashMap<>();
        final Map<Long, Quiz> quizMap = new HashMap<>();

        Context(Collection<LearningItem> items, boolean withDepartments, boolean withQuizzes, boolean withPending) {
            Set<Long> orgIds = new HashSet<>(), userIds = new HashSet<>(), catIds = new HashSet<>(), mediaIds = new HashSet<>(),
                    noteIds = new HashSet<>(), deptIds = new HashSet<>(), quizIds = new HashSet<>(), itemIds = new HashSet<>();
            for (LearningItem i : items) {
                itemIds.add(i.getId());
                orgIds.add(i.getOrganisationId());
                userIds.add(i.getAuthorUserId());
                if (i.getCategoryId() != null) catIds.add(i.getCategoryId());
                if (i.getCoverMediaId() != null) mediaIds.add(i.getCoverMediaId());
                if (i.getKind() == LearningKind.NOTE) noteIds.add(i.getId());
                if (withDepartments) deptIds.addAll(i.getDepartmentIds());
                if (withQuizzes) quizIds.addAll(i.getQuizIds());
            }
            if (!orgIds.isEmpty()) organisations.findAllById(orgIds).forEach(o -> orgs.put(o.getId(), o));
            Set<Long> creatorOrgs = orgs.values().stream().filter(o -> o.getType() == OrganisationType.INDIVIDUAL).map(Organisation::getId).collect(Collectors.toSet());
            if (!creatorOrgs.isEmpty()) profiles.findAllById(creatorOrgs).forEach(p -> creators.put(p.getOrganisationId(), p));
            if (!userIds.isEmpty()) users.findAllById(userIds).forEach(u -> authors.put(u.getUserId(), u));
            if (!catIds.isEmpty()) categories.findAllById(catIds).forEach(c -> cats.put(c.getCatId(), c));
            if (!noteIds.isEmpty()) files.findAllById(noteIds).forEach(f -> noteFiles.put(f.getItemId(), f));
            if (withPending && !itemIds.isEmpty()) revisions.findByItemIdInAndStatus(itemIds, RevisionStatus.PENDING).forEach(r -> pending.put(r.getItemId(), r));
            noteFiles.values().forEach(f -> {
                if (f.getThumbnailMediaId() != null) mediaIds.add(f.getThumbnailMediaId());
            });
            pending.values().forEach(r -> {
                if (r.getCoverMediaId() != null) mediaIds.add(r.getCoverMediaId());
                if (r.getFileThumbnailMediaId() != null) mediaIds.add(r.getFileThumbnailMediaId());
            });
            if (!mediaIds.isEmpty()) assets.findAllById(mediaIds).forEach(a -> media.put(a.getId(), a));
            if (!deptIds.isEmpty()) departments.findAllById(deptIds).forEach(d -> depts.put(d.getId(), d));
            if (!quizIds.isEmpty()) quizzes.findAllById(quizIds).forEach(q -> quizMap.put(q.getQuizId(), q));
        }

        String url(Long mediaId) {
            MediaAsset a = mediaId == null ? null : media.get(mediaId);
            return a == null ? null : MediaView.URL_PREFIX + a.getStorageKey();
        }

        String ownerName(LearningItem i) {
            Organisation o = orgs.get(i.getOrganisationId());
            if (o == null) return null;
            if (o.getType() == OrganisationType.INDIVIDUAL) {
                CreatorProfile p = creators.get(o.getId());
                return p == null ? o.getName() : p.getDisplayName();
            }
            return o.getName();
        }

        String ownerSlug(LearningItem i) {
            Organisation o = orgs.get(i.getOrganisationId());
            return o != null && o.getType() == OrganisationType.INDIVIDUAL ? o.getSlug() : null;
        }

        /** Creators and the platform appear under their public name; college authors under their own name. */
        String authorName(LearningItem i) {
            if (i.getOwnerType() != LearningOwnerType.COLLEGE) return ownerName(i);
            return personName(authors.get(i.getAuthorUserId()));
        }
    }

    static String personName(User u) {
        if (u == null) return null;
        String full = ((u.getFirstName() == null ? "" : u.getFirstName().trim()) + " " + (u.getLastName() == null ? "" : u.getLastName().trim())).trim();
        return full.isEmpty() ? u.getUsername() : full;
    }

    // ---------------------------------------------------------------- public cards and detail

    @Transactional(readOnly = true)
    public List<Card> cards(Collection<LearningItem> list) {
        if (list.isEmpty()) return List.of();
        Context c = new Context(list, false, false, false);
        List<Card> out = new ArrayList<>(list.size());
        for (LearningItem i : list) out.add(card(i, c));
        return out;
    }

    private Card card(LearningItem i, Context c) {
        Category cat = i.getCategoryId() == null ? null : c.cats.get(i.getCategoryId());
        LearningNoteFile f = c.noteFiles.get(i.getId());
        String cover = coverUrl(i, f, c, true);
        return new Card(i.getId(), i.getKind(), i.getSlug(), i.getTitle(), i.getSummary(), i.getCategoryId(), cat == null ? null : cat.getTitle(),
                List.copyOf(i.getTags()), cover, i.getDifficulty(), i.getReadingMinutes(), i.getVisibility(), c.ownerName(i), c.ownerSlug(i),
                c.authorName(i), i.getPublishedAt(), i.getViewCount(), i.getDownloadCount(),
                f == null ? null : f.getPageCount(), f == null ? null : f.getSizeBytes(), path(i));
    }

    /** The reader's view of one item. Related quizzes are limited to the ones this viewer may open. */
    @Transactional(readOnly = true)
    public Detail detail(LearningItem i, LearningViewer viewer) {
        Context c = new Context(List.of(i), false, true, false);
        List<QuizRef> quizRefs = new ArrayList<>();
        for (Long id : i.getQuizIds()) {
            Quiz q = c.quizMap.get(id);
            if (q == null || q.getStatus() != QuizStatus.PUBLISHED) continue;
            if (q.getVisibility() == QuizVisibility.PUBLIC && q.getPublicSlug() != null) quizRefs.add(new QuizRef(q.getQuizId(), q.getTitle(), q.getPublicSlug()));
            else if (q.getVisibility() == QuizVisibility.ORGANISATION && viewer.memberOf(q.getOwnerOrganisationId())) quizRefs.add(new QuizRef(q.getQuizId(), q.getTitle(), null));
        }
        quizRefs.sort(java.util.Comparator.comparing(QuizRef::id));
        boolean hasFile = i.getKind() == LearningKind.NOTE && c.noteFiles.containsKey(i.getId());
        return new Detail(card(i, c), i.getKind().hasBody() ? i.getBodyHtml() : null, i.getVideoUrl(), quizRefs,
                hasFile ? "/api/learning/items/" + i.getId() + "/download" : null, shareUrl(i));
    }

    // ---------------------------------------------------------------- author / admin view

    @Transactional(readOnly = true)
    public List<ItemView> items(List<LearningItem> list, Perspective perspective, QuizActor actor) {
        if (list.isEmpty()) return List.of();
        Context c = new Context(list, true, true, true);
        boolean review = settings.requireReviewForPublic();
        List<ItemView> out = new ArrayList<>(list.size());
        for (LearningItem i : list) out.add(item(i, c, perspective, actor, review));
        return out;
    }

    @Transactional(readOnly = true)
    public ItemView item(LearningItem i, Perspective perspective, QuizActor actor) {
        return items(List.of(i), perspective, actor).get(0);
    }

    private ItemView item(LearningItem i, Context c, Perspective perspective, QuizActor actor, boolean requireReview) {
        Category cat = i.getCategoryId() == null ? null : c.cats.get(i.getCategoryId());
        LearningNoteFile f = c.noteFiles.get(i.getId());
        LearningRevision rev = c.pending.get(i.getId());
        boolean needsReview = LearningRules.needsReview(i.getOwnerType(), i.getVisibility(), requireReview);
        List<DepartmentRef> depts = i.getDepartmentIds().stream().map(c.depts::get).filter(java.util.Objects::nonNull)
                .map(d -> new DepartmentRef(d.getId(), d.getName())).sorted(java.util.Comparator.comparing(DepartmentRef::name)).toList();
        List<QuizRef> quizRefs = i.getQuizIds().stream().map(c.quizMap::get).filter(java.util.Objects::nonNull)
                .map(q -> new QuizRef(q.getQuizId(), q.getTitle(), q.getPublicSlug())).sorted(java.util.Comparator.comparing(QuizRef::id)).toList();
        List<String> allowedVisibility = (actor != null ? LearningRules.allowedVisibility(actor) : visibilityOf(i.getOwnerType())).stream().map(Enum::name).sorted().toList();
        return new ItemView(i.getId(), i.getKind(), i.getOwnerType(), i.getOrganisationId(), c.ownerName(i), i.getAuthorUserId(),
                personName(c.authors.get(i.getAuthorUserId())), i.getTitle(), i.getSlug(), i.getSummary(), i.getBodyHtml(), i.getVideoUrl(),
                i.getCategoryId(), cat == null ? null : cat.getTitle(), List.copyOf(i.getTags()), coverUrl(i, f, c, false), i.getDifficulty(),
                i.getReadingMinutes(), i.getVisibility(), depts, quizRefs, i.getStatus(), i.getReviewNote(), i.getTakenDownReason(),
                i.getSubmittedAt(), i.getPublishedAt(), i.getViewCount(), i.getDownloadCount(), f == null ? null : fileView(f, c),
                rev == null ? null : revisionView(rev, c), revisionRejectedNote(i, rev), needsReview, allowedVisibility,
                LearningActions.of(i, perspective, needsReview, rev != null, f != null), path(i), i.getCreatedAt(), i.getUpdatedAt());
    }

    /**
     * The address of the item's cover. A PUBLIC item keeps the open media address (as before). A college or department item never does: its
     * cover is served only by /api/learning/items/{id}/cover, which checks who is asking (the ?v= part changes when the image is replaced).
     * {@code thumbnailFallback}: a note without a cover shows the first-page thumbnail.
     */
    private String coverUrl(LearningItem i, LearningNoteFile f, Context c, boolean thumbnailFallback) {
        Long media = i.getCoverMediaId();
        if (media == null && thumbnailFallback && f != null) media = f.getThumbnailMediaId();
        if (media == null) return null;
        if (i.getVisibility() == LearningVisibility.PUBLIC) return c.url(media);
        return c.media.containsKey(media) ? "/api/learning/items/" + i.getId() + "/cover?v=" + media : null;
    }

    private static java.util.Set<LearningVisibility> visibilityOf(LearningOwnerType owner) {
        return owner == LearningOwnerType.COLLEGE ? java.util.EnumSet.of(LearningVisibility.COLLEGE, LearningVisibility.DEPARTMENT)
                : java.util.EnumSet.of(LearningVisibility.PUBLIC);
    }

    /** The admin's reason when the latest edit of this published item was turned down (and nothing newer exists). */
    private String revisionRejectedNote(LearningItem i, LearningRevision pending) {
        if (pending != null || i.getStatus() != LearningStatus.PUBLISHED) return null;
        return revisions.findFirstByItemIdOrderByIdDesc(i.getId()).filter(r -> r.getStatus() == RevisionStatus.REJECTED)
                .map(LearningRevision::getReviewNote).orElse(null);
    }

    private FileView fileView(LearningNoteFile f, Context c) {
        return new FileView(f.getOriginalName(), f.getSizeBytes(), f.getPageCount(), c.url(f.getThumbnailMediaId()), f.getUploadedAt(), f.getReplacedCount());
    }

    private RevisionView revisionView(LearningRevision r, Context c) {
        FileView file = r.hasFile() ? new FileView(r.getFileOriginalName(), r.getFileSizeBytes() == null ? 0 : r.getFileSizeBytes(), r.getFilePageCount(),
                c.url(r.getFileThumbnailMediaId()), r.getUpdatedAt(), 0) : null;
        return new RevisionView(r.getId(), r.getTitle(), r.getSummary(), r.getBodyHtml(), r.getVideoUrl(), r.getReadingMinutes(), file,
                c.url(r.getCoverMediaId()), r.getSubmittedAt(), r.isRemoveCover());
    }

    /** Names for the review queue: owner and author of each item. */
    @Transactional(readOnly = true)
    public Map<Long, String[]> ownerAndAuthorNames(Collection<LearningItem> list) {
        Context c = new Context(list, false, false, false);
        Map<Long, String[]> out = new HashMap<>();
        for (LearningItem i : list) out.put(i.getId(), new String[]{c.ownerName(i), personName(c.authors.get(i.getAuthorUserId()))});
        return out;
    }
}
