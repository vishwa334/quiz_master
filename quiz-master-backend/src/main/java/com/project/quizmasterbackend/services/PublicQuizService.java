package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.dto.MyQuizStatusView;
import com.project.quizmasterbackend.dto.PublicHomeView;
import com.project.quizmasterbackend.dto.PublicQuizCard;
import com.project.quizmasterbackend.dto.PublicQuizOwner;
import com.project.quizmasterbackend.dto.PublicQuizPage;
import com.project.quizmasterbackend.dto.PublicQuizRedirect;
import com.project.quizmasterbackend.dto.PublicQuizView;
import com.project.quizmasterbackend.dto.PublicQuizWindow;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.Category;
import com.project.quizmasterbackend.models.CreatorProfile;
import com.project.quizmasterbackend.models.Difficulty;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.repository.CategoryRepository;
import com.project.quizmasterbackend.repository.CreatorProfileRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.PublicQuizRepository;
import com.project.quizmasterbackend.repository.QuizAttemptRepository;
import com.project.quizmasterbackend.repository.QuizQuestionRepository;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.support.QuizAccessPolicy;
import com.project.quizmasterbackend.support.QuizAccessPolicy.Access;
import com.project.quizmasterbackend.support.QuizSlugs;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The public side of quizzes: the landing page data, the explore list, the home rows and what a signed-in person can do with
 * a quiz. A quiz is public only when it is PUBLISHED and PUBLIC, has a public link and its owner is ACTIVE; every other case
 * (draft, private, organisation, suspended owner, unknown link) gives the same 404, so nothing can be probed. Nothing here
 * ever reads a question or an answer. Lists load everything shown with a page in one query each (no N+1).
 */
@Service
public class PublicQuizService {

    public static final int HOME_ROW = 8;
    public static final int DEFAULT_LIMIT = 20;
    public static final int MAX_LIMIT = 50;
    static final int SUMMARY_CHARS = 200;

    private final QuizRepository quizzes;
    private final PublicQuizRepository publicQuizzes;
    private final QuizQuestionRepository links;
    private final OrganisationRepository organisations;
    private final CreatorProfileRepository profiles;
    private final CategoryRepository categories;
    private final PublicQuizSearch search;
    private final PublicSlugService slugs;
    private final PublicHomeCache cache;
    private final QuizAccessService access;
    private final QuizAttemptRepository attempts;
    private final String publicBaseUrl;

    public PublicQuizService(QuizRepository quizzes, PublicQuizRepository publicQuizzes, QuizQuestionRepository links,
                             OrganisationRepository organisations, CreatorProfileRepository profiles, CategoryRepository categories,
                             PublicQuizSearch search, PublicSlugService slugs, PublicHomeCache cache, QuizAccessService access,
                             QuizAttemptRepository attempts,
                             @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.quizzes = quizzes;
        this.publicQuizzes = publicQuizzes;
        this.links = links;
        this.organisations = organisations;
        this.profiles = profiles;
        this.categories = categories;
        this.search = search;
        this.slugs = slugs;
        this.cache = cache;
        this.access = access;
        this.attempts = attempts;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** A public link resolved: either the quiz, or the current link of a quiz whose old link was used. */
    public record Resolved(PublicQuizView view, String redirectTo) {
    }

    /** The one 404 of the public pages: the same body whatever the reason. */
    public static ApiException notFound() {
        return new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "This quiz is not available");
    }

    public String shareUrl(String slug) {
        return publicBaseUrl + "/quiz/" + slug;
    }

    // ---------------------------------------------------------------- one quiz

    /** PublicQuizView, or PublicQuizRedirect for an old link; 404 for anything that is not public. */
    @Transactional(readOnly = true)
    public Object detail(String rawSlug) {
        Resolved r = resolve(rawSlug);
        return r.redirectTo() != null ? new PublicQuizRedirect(r.redirectTo()) : r.view();
    }

    @Transactional(readOnly = true)
    public Resolved resolve(String rawSlug) {
        String slug = QuizSlugs.normalise(rawSlug);
        if (!QuizSlugs.valid(slug)) throw notFound();
        Quiz live = quizzes.findByPublicSlug(slug).orElse(null);
        if (live != null) {
            Organisation owner = publicOwner(live);
            if (owner == null) throw notFound();
            return new Resolved(view(live, owner), null);
        }
        Quiz renamed = slugs.quizOfOldSlug(slug).flatMap(quizzes::findById).orElse(null);
        if (renamed == null || publicOwner(renamed) == null) throw notFound();
        return new Resolved(null, renamed.getPublicSlug());
    }

    /** The public quiz behind a link, following an old link to the quiz; 404 when it is not public. */
    @Transactional(readOnly = true)
    public Quiz publicQuiz(String rawSlug) {
        String slug = QuizSlugs.normalise(rawSlug);
        if (!QuizSlugs.valid(slug)) throw notFound();
        Quiz q = quizzes.findByPublicSlug(slug).or(() -> slugs.quizOfOldSlug(slug).flatMap(quizzes::findById)).orElse(null);
        if (q == null || publicOwner(q) == null) throw notFound();
        return q;
    }

    /** The owner organisation when the quiz is public (PUBLISHED, PUBLIC, linked, owner ACTIVE), else null. */
    private Organisation publicOwner(Quiz q) {
        if (q.getStatus() != QuizStatus.PUBLISHED || q.getVisibility() != QuizVisibility.PUBLIC || q.getPublicSlug() == null) return null;
        Organisation o = organisations.findById(q.getOwnerOrganisationId()).orElse(null);
        return o != null && o.getStatus() == OrganisationStatus.ACTIVE ? o : null;
    }

    private PublicQuizView view(Quiz q, Organisation owner) {
        Object[] stats = links.activeStatsOf(List.of(q.getQuizId())).stream().findFirst().orElse(null);
        CreatorProfile profile = owner.getType() == OrganisationType.INDIVIDUAL ? profiles.findById(owner.getId()).orElse(null) : null;
        Category c = q.getCategory();
        boolean engine = !links.quizIdsNeedingEngine(List.of(q.getQuizId())).isEmpty();
        return new PublicQuizView(q.getQuizId(), q.getPublicSlug(), q.getTitle(), q.getDescription(), q.getInstructions(),
                owner(owner, profile), c == null ? null : c.getCatId(), c == null ? null : c.getTitle(), q.getDifficulty(),
                stats == null ? 0 : ((Long) stats[1]).intValue(), q.getDurationMinutes(),
                stats == null ? BigDecimal.ZERO : (BigDecimal) stats[2], q.getPassMarks(), q.isNegativeMarking(),
                q.getPricePaise(), q.getCurrency(), q.getPricePaise() == 0, q.getMaxAttempts(), window(q), engine,
                q.getPublishedAt(), shareUrl(q.getPublicSlug()));
    }

    // ---------------------------------------------------------------- lists

    /** limit: null = 20, 1-50 allowed (else 400). */
    public static int limit(Integer requested) {
        if (requested == null) return DEFAULT_LIMIT;
        if (requested < 1 || requested > MAX_LIMIT) throw new IllegalArgumentException("limit must be 1-50");
        return requested;
    }

    @Transactional(readOnly = true)
    public PublicQuizPage list(String text, Long categoryId, Difficulty difficulty, Boolean free, String ownerSlug,
                               PublicQuizSearch.Sort sort, String cursor, int limit) {
        List<Long> categoryIds = categoryId == null ? null : categories.findIdWithChildren(categoryId);
        String q = text == null ? null : text.trim().length() > 100 ? text.trim().substring(0, 100) : text;
        PublicQuizSearch.Result r = search.search(new PublicQuizSearch.Filters(q, categoryIds, difficulty, free, ownerSlug),
                sort == null ? PublicQuizSearch.Sort.LATEST : sort, cursor, limit);
        return new PublicQuizPage(cards(inOrder(r.ids(), loadPublic(r.ids()))), r.nextCursor());
    }

    /** Featured (admin pins), Popular (attempts in the last 30 days) and Latest rows, at most 8 each, cached for 60 seconds. */
    @Transactional(readOnly = true)
    public PublicHomeView home() {
        return cache.get(() -> {
            List<Quiz> featured = publicQuizzes.featured(PageRequest.of(0, HOME_ROW));
            List<Long> popularIds = search.popularNow(HOME_ROW);
            List<Quiz> popular = inOrder(popularIds, loadPublic(popularIds));
            List<Quiz> latest = publicQuizzes.latest(PageRequest.of(0, HOME_ROW));
            // one batch for the three rows
            Map<Long, Quiz> all = new LinkedHashMap<>();
            for (List<Quiz> row : List.of(featured, popular, latest)) row.forEach(q -> all.putIfAbsent(q.getQuizId(), q));
            Map<Long, PublicQuizCard> card = cards(List.copyOf(all.values())).stream()
                    .collect(Collectors.toMap(PublicQuizCard::id, Function.identity()));
            return new PublicHomeView(pick(featured, card), pick(popular, card), pick(latest, card));
        });
    }

    private List<Quiz> loadPublic(List<Long> ids) {
        return ids.isEmpty() ? List.of() : publicQuizzes.publicByIds(ids);
    }

    private static List<PublicQuizCard> pick(List<Quiz> row, Map<Long, PublicQuizCard> card) {
        return row.stream().map(q -> card.get(q.getQuizId())).toList();
    }

    private static List<Quiz> inOrder(List<Long> ids, List<Quiz> found) {
        Map<Long, Quiz> byId = found.stream().collect(Collectors.toMap(Quiz::getQuizId, Function.identity()));
        return ids.stream().map(byId::get).filter(java.util.Objects::nonNull).toList();
    }

    /** Cards for a page: question stats, owners and creator photos come from one query each. */
    List<PublicQuizCard> cards(List<Quiz> page) {
        if (page.isEmpty()) return List.of();
        List<Long> ids = page.stream().map(Quiz::getQuizId).toList();
        Map<Long, Object[]> stats = new HashMap<>();
        for (Object[] r : links.activeStatsOf(ids)) stats.put((Long) r[0], r);
        Set<Long> ownerIds = page.stream().map(Quiz::getOwnerOrganisationId).collect(Collectors.toSet());
        Map<Long, Organisation> owners = organisations.findAllById(ownerIds).stream().collect(Collectors.toMap(Organisation::getId, o -> o));
        Set<Long> creatorIds = new HashSet<>();
        owners.values().forEach(o -> {
            if (o.getType() == OrganisationType.INDIVIDUAL) creatorIds.add(o.getId());
        });
        Map<Long, CreatorProfile> creators = creatorIds.isEmpty() ? Map.of()
                : profiles.findAllById(creatorIds).stream().collect(Collectors.toMap(CreatorProfile::getOrganisationId, p -> p));
        return page.stream().map(q -> {
            Object[] s = stats.get(q.getQuizId());
            Category c = q.getCategory();
            Organisation o = owners.get(q.getOwnerOrganisationId());
            return new PublicQuizCard(q.getQuizId(), q.getPublicSlug(), q.getTitle(), summary(q.getDescription()),
                    c == null ? null : c.getCatId(), c == null ? null : c.getTitle(), q.getDifficulty(),
                    s == null ? 0 : ((Long) s[1]).intValue(), q.getDurationMinutes(), s == null ? BigDecimal.ZERO : (BigDecimal) s[2],
                    q.getPricePaise(), q.getCurrency(), q.getPricePaise() == 0,
                    o == null ? null : owner(o, creators.get(o.getId())), window(q), q.getPublishedAt());
        }).toList();
    }

    // ---------------------------------------------------------------- signed-in status

    /** What the signed-in caller can do with the public quiz behind this link now. */
    @Transactional(readOnly = true)
    public MyQuizStatusView myStatus(String rawSlug) {
        Quiz q = publicQuiz(rawSlug);
        Access a = access.access(q);
        if (a == Access.NONE) throw notFound();
        long used = access.attemptsUsed(q.getQuizId());
        String reason = null;
        var viewer = access.viewer();
        Long running = viewer == null ? null : attempts.runningOf(viewer.userId(), List.of(q.getQuizId()), Instant.now()).stream()
                .map(r -> (Long) r[1]).findFirst().orElse(null);
        try {
            // The exam engine takes every question type: no engine check. A running attempt can always be resumed.
            if (running == null) {
                access.requireVerifiedToStart(a);
                access.requireCanTake(q, a, false, false);
            }
        } catch (ApiException e) {
            reason = switch (e.code()) {
                case "EMAIL_NOT_VERIFIED" -> "EMAIL_NOT_VERIFIED";
                case "PAYMENT_REQUIRED" -> "PAYMENT_REQUIRED";
                case "EXAM_NOT_OPEN", "EXAM_CLOSED" -> "WINDOW";
                case "ATTEMPTS_EXHAUSTED" -> "ATTEMPTS";
                default -> throw e;
            };
        }
        return new MyQuizStatusView(q.getQuizId(), q.getPublicSlug(), used, q.getMaxAttempts(), reason == null, reason,
                QuizAccessPolicy.windowState(q, Instant.now()), running);
    }

    // ---------------------------------------------------------------- pieces

    static PublicQuizWindow window(Quiz q) {
        PublicQuizWindow.State state = switch (QuizAccessPolicy.windowState(q, Instant.now())) {
            case UPCOMING -> PublicQuizWindow.State.UPCOMING;
            case CLOSED -> PublicQuizWindow.State.CLOSED;
            case AVAILABLE -> PublicQuizWindow.State.OPEN;
        };
        return new PublicQuizWindow(q.getStartsAt(), q.getEndsAt(), state);
    }

    static PublicQuizOwner owner(Organisation o, CreatorProfile profile) {
        if (o.getType() == OrganisationType.INDIVIDUAL) {
            String photo = profile == null || profile.getPhotoKey() == null ? null : MediaView.URL_PREFIX + profile.getPhotoKey();
            return new PublicQuizOwner(o.getType(), profile == null ? o.getName() : profile.getDisplayName(), o.getSlug(), photo);
        }
        return new PublicQuizOwner(o.getType(), o.getName(), null, null);
    }

    static String summary(String description) {
        if (description == null) return null;
        String d = description.trim().replaceAll("\\s+", " ");
        if (d.isEmpty()) return null;
        return d.length() <= SUMMARY_CHARS ? d : d.substring(0, SUMMARY_CHARS - 1).trim() + "\u2026";
    }
}
