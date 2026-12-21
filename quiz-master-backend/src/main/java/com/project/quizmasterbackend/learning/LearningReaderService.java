package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.learning.LearningDtos.Card;
import com.project.quizmasterbackend.learning.LearningDtos.CardPage;
import com.project.quizmasterbackend.learning.LearningDtos.CategoryCount;
import com.project.quizmasterbackend.learning.LearningDtos.Detail;
import com.project.quizmasterbackend.learning.LearningDtos.DetailOrRedirect;
import com.project.quizmasterbackend.learning.LearningDtos.Home;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import com.project.quizmasterbackend.storage.StorageService;
import com.project.quizmasterbackend.support.QuizSlugs;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The reading side: the public lists (no login), the member feed (public plus the reader's college and departments), one item by its link,
 * the home rows and the note download. A visitor sees only PUBLISHED, PUBLIC items of ACTIVE owners; a signed-in college member also
 * sees what is shared with their college or department. Everything else is the same 404 as an item that does not exist. Lists load
 * everything they show in a few queries for the whole page; counters are updated without touching the item.
 */
@Service
public class LearningReaderService {

    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 50;
    public static final int HOME_ROW = 8;
    static final int DOWNLOADS_PER_WINDOW = 120;
    static final Duration DOWNLOAD_WINDOW = Duration.ofMinutes(10);

    private final LearningItemRepository items;
    private final LearningNoteFileRepository noteFiles;
    private final LearningSearch search;
    private final LearningViews views;
    private final LearningAccess access;
    private final LearningStats stats;
    private final LearningSettings settings;
    private final OrganisationRepository organisations;
    private final CategoryRepository categories;
    private final StorageService storage;
    private final PublicRateLimiter limiter;
    private final NamedParameterJdbcTemplate jdbc;
    private final long homeCacheMillis;

    private volatile Home cachedHome;
    private volatile long cachedHomeUntil;

    public LearningReaderService(LearningItemRepository items, LearningNoteFileRepository noteFiles, LearningSearch search, LearningViews views,
                                 LearningAccess access, LearningStats stats, LearningSettings settings, OrganisationRepository organisations,
                                 CategoryRepository categories, StorageService storage, PublicRateLimiter limiter, NamedParameterJdbcTemplate jdbc,
                                 @Value("${app.learning.home-cache-seconds:60}") long homeCacheSeconds) {
        this.items = items;
        this.noteFiles = noteFiles;
        this.search = search;
        this.views = views;
        this.access = access;
        this.stats = stats;
        this.settings = settings;
        this.organisations = organisations;
        this.categories = categories;
        this.storage = storage;
        this.limiter = limiter;
        this.jdbc = jdbc;
        this.homeCacheMillis = homeCacheSeconds * 1000;
    }

    /** The one 404 of the reading side: the same body whatever the reason. */
    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This content is not available");
    }

    /** limit: null = 20, 1-50 allowed (else 400). */
    public static int limit(Integer requested) {
        if (requested == null) return DEFAULT_LIMIT;
        if (requested < 1 || requested > MAX_LIMIT) throw new IllegalArgumentException("limit must be 1-50");
        return requested;
    }

    // ---------------------------------------------------------------- lists

    /** What a visitor sees: public content only. */
    @Transactional(readOnly = true)
    public CardPage publicList(String kind, Long categoryId, String text, String tag, LearningSearch.Sort sort, String cursor, int limit) {
        return list(kind, categoryId, text, tag, sort, cursor, limit, null);
    }

    /** What a signed-in member sees: public content plus the content of their college and departments. */
    @Transactional(readOnly = true)
    public CardPage feed(String kind, Long categoryId, String text, String tag, LearningSearch.Sort sort, String cursor, int limit) {
        return list(kind, categoryId, text, tag, sort, cursor, limit, access.viewer());
    }

    private CardPage list(String kind, Long categoryId, String text, String tag, LearningSearch.Sort sort, String cursor, int limit, LearningViewer viewer) {
        LearningKind k = null;
        if (kind != null && !kind.isBlank()) k = LearningKind.parse(kind).orElseThrow(() -> new IllegalArgumentException("kind must be tutorial, blog or note"));
        List<Long> categoryIds = categoryId == null ? null : categories.findIdWithChildren(categoryId);
        String q = text == null || text.isBlank() ? null : text.trim().length() > 100 ? text.trim().substring(0, 100) : text.trim();
        LearningSearch.Result r = search.search(new LearningSearch.Filters(k, categoryIds, q, tag, viewer),
                sort == null ? LearningSearch.Sort.LATEST : sort, cursor, limit);
        return new CardPage(cardsInOrder(r.ids()), r.nextCursor());
    }

    private List<Card> cardsInOrder(List<Long> ids) {
        if (ids.isEmpty()) return List.of();
        Map<Long, LearningItem> byId = items.findByIdIn(ids).stream().collect(Collectors.toMap(LearningItem::getId, Function.identity()));
        List<LearningItem> ordered = ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
        return views.cards(ordered);
    }

    // ---------------------------------------------------------------- one item

    /**
     * The item behind /learn/{kind}/{slug}: the detail, or the new slug when an old link was used. 404 when the viewer may not read it.
     * A view is counted once per person and item in each window (never for the item's own author).
     */
    @Transactional(readOnly = true)
    public DetailOrRedirect detail(String kindWord, String rawSlug, String clientAddress) {
        LearningKind kind = LearningKind.parse(kindWord).orElseThrow(LearningReaderService::notFound);
        String slug = QuizSlugs.normalise(rawSlug);
        if (!QuizSlugs.valid(slug)) throw notFound();
        LearningViewer viewer = access.viewer();
        LearningItem item = items.findByKindAndSlug(kind, slug).orElse(null);
        if (item == null) {
            Long id = stats.itemOfOldSlug(kind, slug);
            LearningItem renamed = id == null ? null : items.findById(id).orElse(null);
            if (renamed == null || !readable(renamed, viewer)) throw notFound();
            return new DetailOrRedirect(null, renamed.getSlug());
        }
        if (!readable(item, viewer)) throw notFound();
        Detail d = views.detail(item, viewer);
        boolean own = viewer.signedIn() && viewer.userId() == item.getAuthorUserId().longValue();
        if (!own) stats.recordView(item.getId(), viewer.signedIn() ? "u" + viewer.userId() : "ip" + clientAddress);
        return new DetailOrRedirect(d, null);
    }

    /** The item when this viewer may read it now (PUBLISHED, owner ACTIVE, visibility), for the search-engine pages as well. */
    @Transactional(readOnly = true)
    public LearningItem readableItem(String kindWord, String rawSlug, LearningViewer viewer) {
        LearningKind kind = LearningKind.parse(kindWord).orElse(null);
        String slug = QuizSlugs.normalise(rawSlug);
        if (kind == null || !QuizSlugs.valid(slug)) return null;
        LearningItem item = items.findByKindAndSlug(kind, slug).orElse(null);
        return item != null && readable(item, viewer) ? item : null;
    }

    /** The current slug when the link is an old one of a readable item, else null (the search-engine pages answer with a 301). */
    @Transactional(readOnly = true)
    public String redirectOf(String kindWord, String rawSlug, LearningViewer viewer) {
        LearningKind kind = LearningKind.parse(kindWord).orElse(null);
        String slug = QuizSlugs.normalise(rawSlug);
        if (kind == null || !QuizSlugs.valid(slug)) return null;
        Long id = stats.itemOfOldSlug(kind, slug);
        LearningItem item = id == null ? null : items.findById(id).orElse(null);
        return item != null && readable(item, viewer) ? item.getSlug() : null;
    }

    private boolean readable(LearningItem item, LearningViewer viewer) {
        boolean ownerActive = organisations.findById(item.getOrganisationId()).map(o -> o.getStatus() == OrganisationStatus.ACTIVE).orElse(false);
        return LearningAccess.canRead(item, ownerActive, viewer);
    }

    // ---------------------------------------------------------------- download

    /** A note's PDF ready to stream. {@code counted} is false for a preview by the author or the admin. */
    public record Download(Resource resource, String filename, long sizeBytes, boolean counted) {
    }

    /**
     * The PDF of a note. Readers follow the visibility rules (PUBLIC notes are open to visitors unless the admin switched on
     * "login required"); the author and the platform admin may fetch it in any status without being counted. A download is counted once
     * per request, except a continuation (Range) request. Rate limited per address.
     */
    @Transactional(readOnly = true)
    public Download download(long id, String clientAddress, boolean count) {
        LearningViewer viewer = access.viewer();
        limiter.check("learn-dl:" + clientAddress, DOWNLOADS_PER_WINDOW, DOWNLOAD_WINDOW);
        LearningItem item = items.findById(id).orElseThrow(LearningReaderService::notFound);
        boolean own = viewer.signedIn() && viewer.userId() == item.getAuthorUserId().longValue();
        boolean preview = own || viewer.platformAdmin();
        if (item.getKind() != LearningKind.NOTE) throw notFound();
        if (!preview && !readable(item, viewer)) throw notFound();
        if (!preview && !viewer.signedIn() && settings.requireLoginForNoteDownload()) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "LOGIN_REQUIRED", "Sign in to download this note");
        }
        LearningNoteFile f = noteFiles.findById(id).orElseThrow(LearningReaderService::notFound);
        Resource r = storage.load(f.getStorageKey()).orElseThrow(LearningReaderService::notFound);
        boolean counted = !preview && count;
        if (counted) stats.recordDownload(id, viewer.signedIn() ? viewer.userId() : null);
        return new Download(r, LearningRules.downloadName(item.getTitle(), f.getOriginalName()), f.getSizeBytes(), counted);
    }

    // ---------------------------------------------------------------- cover

    /** A cover image ready to stream. {@code open}: the item is PUBLIC, so the response may be cached by anyone. */
    public record Cover(Resource resource, String contentType, long sizeBytes, boolean open) {
    }

    /**
     * The cover of an item (a note without a cover shows the thumbnail of its first page). Readers follow the same visibility rules as the
     * item itself; the author, the college admin of the owning college and the platform admin may see it in any status. Anything else is
     * the same 404 as a missing item. This is the only way a college-only or department-only cover is served.
     */
    @Transactional(readOnly = true)
    public Cover cover(long id) {
        LearningViewer viewer = access.viewer();
        LearningItem item = items.findById(id).orElseThrow(LearningReaderService::notFound);
        boolean own = viewer.signedIn() && viewer.userId() == item.getAuthorUserId().longValue();
        boolean manager = viewer.platformAdmin() || (viewer.collegeAdmin() && viewer.memberOf(item.getOrganisationId()));
        if (!own && !manager && !readable(item, viewer)) throw notFound();
        Long mediaId = item.getCoverMediaId();
        if (mediaId == null && item.getKind() == LearningKind.NOTE) {
            mediaId = noteFiles.findById(id).map(LearningNoteFile::getThumbnailMediaId).orElse(null);
        }
        if (mediaId == null) throw notFound();
        List<Map<String, Object>> rows = jdbc.queryForList("select storage_key, content_type, size_bytes from media_asset where id = :id", Map.of("id", mediaId));
        if (rows.isEmpty()) throw notFound();
        Map<String, Object> a = rows.get(0);
        Resource r = storage.load((String) a.get("storage_key")).orElseThrow(LearningReaderService::notFound);
        return new Cover(r, (String) a.get("content_type"), ((Number) a.get("size_bytes")).longValue(), item.getVisibility() == LearningVisibility.PUBLIC);
    }

    // ---------------------------------------------------------------- home

    /** Categories with how many public items each holds, the latest tutorials and blogs, and the most popular notes (cached for a minute). */
    @Transactional(readOnly = true)
    public Home home() {
        long now = System.currentTimeMillis();
        Home cached = cachedHome;
        if (homeCacheMillis > 0 && cached != null && now < cachedHomeUntil) return cached;
        Home fresh = settings.homeRowsVisible()
                ? new Home(categoryCounts(), latest(LearningKind.TUTORIAL), latest(LearningKind.BLOG), popularNotes(), true)
                : new Home(List.of(), List.of(), List.of(), List.of(), false);
        cachedHome = fresh;
        cachedHomeUntil = now + homeCacheMillis;
        return fresh;
    }

    private List<Card> latest(LearningKind kind) {
        return cardsInOrder(search.search(new LearningSearch.Filters(kind, null, null, null, null), LearningSearch.Sort.LATEST, null, HOME_ROW).ids());
    }

    private List<Card> popularNotes() {
        return cardsInOrder(search.search(new LearningSearch.Filters(LearningKind.NOTE, null, null, null, null), LearningSearch.Sort.POPULAR, null, HOME_ROW).ids());
    }

    /** Every active category with the number of public items in it; a subject also counts the items of its subcategories. */
    private List<CategoryCount> categoryCounts() {
        Map<Long, Long> own = new HashMap<>();
        jdbc.query("SELECT i.category_id, count(*) FROM learning_item i JOIN organisation o ON o.id = i.organisation_id "
                + "WHERE i.status = 'PUBLISHED' AND i.visibility = 'PUBLIC' AND o.status = 'ACTIVE' AND i.category_id IS NOT NULL GROUP BY i.category_id",
                rs -> {
                    own.put(rs.getLong(1), rs.getLong(2));
                });
        List<Category> all = categories.findAllOrdered(false);
        Map<Long, Long> total = new HashMap<>(own);
        for (Category c : all) {
            if (c.getParentId() != null) total.merge(c.getParentId(), own.getOrDefault(c.getCatId(), 0L), Long::sum);
        }
        List<CategoryCount> out = new ArrayList<>();
        for (Category c : all) out.add(new CategoryCount(c.getCatId(), c.getTitle(), c.getParentId(), total.getOrDefault(c.getCatId(), 0L)));
        return out;
    }

    /** For tests and admin tools that need the next home page to be fresh. */
    public void evictHome() {
        cachedHome = null;
    }
}
