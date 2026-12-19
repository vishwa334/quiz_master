package com.project.quizmasterbackend.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.dto.PublicCreatorRedirect;
import com.project.quizmasterbackend.dto.PublicCreatorView;
import com.project.quizmasterbackend.dto.PublicQuizView;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.learning.LearningDtos;
import com.project.quizmasterbackend.learning.LearningItem;
import com.project.quizmasterbackend.learning.LearningKind;
import com.project.quizmasterbackend.learning.LearningReaderService;
import com.project.quizmasterbackend.learning.LearningViewer;
import com.project.quizmasterbackend.learning.LearningViews;
import com.project.quizmasterbackend.learning.RichText;
import com.project.quizmasterbackend.support.SeoHtml;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The HTML that crawlers and link previews get for /quiz/{slug}, /creator/{slug} and /explore: the web app's own index.html
 * (path from app.frontend.index-path) with this page's tags put in head, so the React app still runs for people. When the
 * file is not available a small page with the same tags and a redirect script is served instead. An unknown, private or
 * suspended page gets generic tags and status 404, the same for every reason.
 */
@Service
public class SeoPageService {

    private static final Logger log = LoggerFactory.getLogger(SeoPageService.class);

    /** The answer for one route: status 200, 301 (redirect to a new path) or 404, and the HTML to send (null for 301). */
    public record Page(int status, String html, String redirectTo) {
    }

    private final PublicQuizService quizzes;
    private final CreatorService creators;
    private final LearningReaderService learning;
    private final LearningViews learningViews;
    private final ObjectMapper json;
    private final String baseUrl;
    private final String siteName;
    private final String defaultImage;
    private final Path indexPath;

    private volatile String cachedIndex;
    private volatile long cachedModified = -1;

    public SeoPageService(PublicQuizService quizzes, CreatorService creators, LearningReaderService learning, LearningViews learningViews, ObjectMapper json,
                          @Value("${app.public-base-url:http://localhost:3000}") String baseUrl,
                          @Value("${app.seo.site-name:Quiz Master}") String siteName,
                          @Value("${app.seo.default-image:/logo512.png}") String defaultImage,
                          @Value("${app.frontend.index-path:}") String indexPath) {
        this.quizzes = quizzes;
        this.creators = creators;
        this.learning = learning;
        this.learningViews = learningViews;
        this.json = json;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
        this.siteName = siteName;
        this.defaultImage = defaultImage;
        this.indexPath = indexPath == null || indexPath.isBlank() ? null : Path.of(indexPath.trim());
    }

    // ---------------------------------------------------------------- routes

    public Page quiz(String slug) {
        PublicQuizService.Resolved r;
        try {
            r = quizzes.resolve(slug);
        } catch (ApiException e) {
            return notFound();
        }
        if (r.redirectTo() != null) return new Page(301, null, "/quiz/" + r.redirectTo());
        PublicQuizView q = r.view();
        String path = "/quiz/" + q.slug();
        String owner = q.owner() == null ? null : q.owner().name();
        String price = q.free() ? "Free" : rupees(q.pricePaise());
        String fallback = q.questionCount() + " questions"
                + (q.durationMinutes() == null ? "" : ", " + q.durationMinutes() + " minutes") + ". " + price + " quiz"
                + (owner == null ? "." : " by " + owner + ".");
        String description = SeoHtml.shorten(q.description() != null && !q.description().isBlank() ? q.description() : fallback);
        String image = q.owner() != null && q.owner().avatarUrl() != null ? baseUrl + q.owner().avatarUrl() : defaultImage();
        SeoHtml.Meta meta = new SeoHtml.Meta(siteName, q.title() + " | " + siteName, description, baseUrl + path, image, "website", false,
                SeoHtml.jsonLd(json, quizLd(q, path, description)));
        return new Page(200, render(meta, path), null);
    }

    public Page creator(String slug) {
        Object result;
        try {
            result = creators.publicPage(slug);
        } catch (ApiException | NotFoundException e) {
            return notFound();
        }
        if (result instanceof PublicCreatorRedirect r) return new Page(301, null, "/creator/" + r.redirectTo());
        PublicCreatorView c = (PublicCreatorView) result;
        String path = "/creator/" + c.slug();
        String description = SeoHtml.shorten(c.bio() != null && !c.bio().isBlank() ? c.bio()
                : "Quizzes by " + c.displayName() + (c.qualifications() == null ? "" : ", " + c.qualifications()) + ".");
        String image = c.photoUrl() != null ? baseUrl + c.photoUrl() : defaultImage();
        Map<String, Object> ld = new LinkedHashMap<>();
        ld.put("@context", "https://schema.org");
        ld.put("@type", "Person");
        ld.put("name", c.displayName());
        ld.put("url", baseUrl + path);
        if (c.bio() != null) ld.put("description", c.bio());
        if (c.photoUrl() != null) ld.put("image", image);
        List<String> same = new ArrayList<>();
        if (c.links() != null) {
            for (String l : new String[]{c.links().website(), c.links().youtube(), c.links().linkedin()}) if (l != null) same.add(l);
        }
        if (!same.isEmpty()) ld.put("sameAs", same);
        SeoHtml.Meta meta = new SeoHtml.Meta(siteName, c.displayName() + " | " + siteName, description, baseUrl + path, image, "profile", false,
                SeoHtml.jsonLd(json, ld));
        return new Page(200, render(meta, path), null);
    }

    public Page explore() {
        String path = "/explore";
        SeoHtml.Meta meta = new SeoHtml.Meta(siteName, "Explore quizzes | " + siteName,
                "Browse free and paid quizzes from colleges, teachers and creators, and test yourself in minutes.",
                baseUrl + path, defaultImage(), "website", false, null);
        return new Page(200, render(meta, path), null);
    }

    /** /learn/{tutorial|blog|note}/{slug}: public, published items only; an old link answers 301, anything else the generic 404 page. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public Page learning(String kindWord, String slug) {
        LearningItem item = learning.readableItem(kindWord, slug, LearningViewer.ANONYMOUS);
        if (item == null || item.getVisibility() != com.project.quizmasterbackend.learning.LearningVisibility.PUBLIC) {
            String current = learning.redirectOf(kindWord, slug, LearningViewer.ANONYMOUS);
            if (current != null) {
                LearningKind k = LearningKind.parse(kindWord).orElseThrow();
                return new Page(301, null, "/learn/" + k.word() + "/" + current);
            }
            return notFound();
        }
        LearningDtos.Detail d = learningViews.detail(item, LearningViewer.ANONYMOUS);
        LearningDtos.Card c = d.card();
        String path = c.path();
        String fallback = item.getKind().hasBody() ? RichText.excerpt(item.getBodyHtml(), SeoHtml.DESCRIPTION_CHARS) : item.getKind().label() + " by " + c.ownerName() + ".";
        String description = SeoHtml.shorten(c.summary() != null && !c.summary().isBlank() ? c.summary() : fallback);
        String image = c.coverUrl() != null ? baseUrl + c.coverUrl() : defaultImage();
        Map<String, Object> ld = new LinkedHashMap<>();
        ld.put("@context", "https://schema.org");
        ld.put("@type", switch (item.getKind()) {
            case BLOG -> "BlogPosting";
            case TUTORIAL -> "Article";
            case NOTE -> "LearningResource";
        });
        ld.put("headline", c.title());
        if (description != null) ld.put("description", description);
        ld.put("url", baseUrl + path);
        if (c.coverUrl() != null) ld.put("image", image);
        if (item.getKind() == LearningKind.NOTE) ld.put("learningResourceType", "Notes");
        if (c.ownerName() != null) {
            Map<String, Object> author = new LinkedHashMap<>();
            author.put("@type", c.ownerSlug() != null ? "Person" : "Organization");
            author.put("name", c.ownerName());
            if (c.ownerSlug() != null) author.put("url", baseUrl + "/creator/" + c.ownerSlug());
            ld.put("author", author);
        }
        if (c.publishedAt() != null) ld.put("datePublished", c.publishedAt().atZone(ZoneOffset.UTC).toLocalDate().toString());
        if (item.getUpdatedAt() != null) ld.put("dateModified", item.getUpdatedAt().atZone(ZoneOffset.UTC).toLocalDate().toString());
        if (c.categoryTitle() != null) ld.put("about", c.categoryTitle());
        ld.put("isAccessibleForFree", true);
        SeoHtml.Meta meta = new SeoHtml.Meta(siteName, c.title() + " | " + siteName, description, baseUrl + path, image, "article", false, SeoHtml.jsonLd(json, ld));
        return new Page(200, render(meta, path), null);
    }

    /** /learn and its three list pages (tutorials, blogs, notes). */
    public Page learningHub(String listWord) {
        String path = "/learn";
        String title = "Learn";
        String description = "Free tutorials, blogs and PDF notes from colleges, teachers and creators.";
        if (listWord != null) {
            LearningKind k = LearningKind.parse(listWord).filter(x -> x.plural().equals(listWord.trim().toLowerCase(java.util.Locale.ROOT))).orElse(null);
            if (k == null) return notFound();
            path = "/learn/" + k.plural();
            title = k == LearningKind.TUTORIAL ? "Tutorials" : k == LearningKind.BLOG ? "Blogs" : "PDF notes";
            description = "Free " + title.toLowerCase(java.util.Locale.ROOT) + " to learn from and share.";
        }
        SeoHtml.Meta meta = new SeoHtml.Meta(siteName, title + " | " + siteName, description, baseUrl + path, defaultImage(), "website", false, null);
        return new Page(200, render(meta, path), null);
    }

    // ---------------------------------------------------------------- helpers

    private Page notFound() {
        SeoHtml.Meta meta = new SeoHtml.Meta(siteName, siteName, null, baseUrl + "/", defaultImage(), "website", true, null);
        return new Page(404, render(meta, "/"), null);
    }

    private String defaultImage() {
        return defaultImage.startsWith("http") ? defaultImage : baseUrl + (defaultImage.startsWith("/") ? "" : "/") + defaultImage;
    }

    private Map<String, Object> quizLd(PublicQuizView q, String path, String description) {
        Map<String, Object> ld = new LinkedHashMap<>();
        ld.put("@context", "https://schema.org");
        ld.put("@type", "Quiz");
        ld.put("name", q.title());
        if (description != null) ld.put("description", description);
        ld.put("url", baseUrl + path);
        if (q.categoryTitle() != null) ld.put("about", q.categoryTitle());
        if (q.owner() != null) {
            Map<String, Object> author = new LinkedHashMap<>();
            author.put("@type", q.owner().type() == com.project.quizmasterbackend.models.OrganisationType.INDIVIDUAL ? "Person" : "Organization");
            author.put("name", q.owner().name());
            if (q.owner().slug() != null) author.put("url", baseUrl + "/creator/" + q.owner().slug());
            ld.put("author", author);
        }
        if (q.publishedAt() != null) ld.put("datePublished", q.publishedAt().atZone(ZoneOffset.UTC).toLocalDate().toString());
        if (q.durationMinutes() != null) ld.put("timeRequired", "PT" + q.durationMinutes() + "M");
        ld.put("isAccessibleForFree", q.free());
        if (!q.free()) {
            Map<String, Object> offer = new LinkedHashMap<>();
            offer.put("@type", "Offer");
            offer.put("price", java.math.BigDecimal.valueOf(q.pricePaise(), 2).toPlainString());
            offer.put("priceCurrency", q.currency());
            offer.put("url", baseUrl + path);
            ld.put("offers", offer);
        }
        return ld;
    }

    static String rupees(long paise) {
        return paise % 100 == 0 ? "\u20B9" + paise / 100 : "\u20B9" + java.math.BigDecimal.valueOf(paise, 2).toPlainString();
    }

    private String render(SeoHtml.Meta meta, String path) {
        String index = index();
        return index != null ? SeoHtml.inject(index, meta) : SeoHtml.minimal(meta, baseUrl, path, json);
    }

    /** The web app's built index.html, re-read when the file changes; null when it is not configured or cannot be read. */
    private String index() {
        if (indexPath == null) return null;
        try {
            long modified = Files.getLastModifiedTime(indexPath).toMillis();
            if (cachedIndex == null || modified != cachedModified) {
                cachedIndex = Files.readString(indexPath, StandardCharsets.UTF_8);
                cachedModified = modified;
            }
            return cachedIndex;
        } catch (IOException e) {
            log.warn("The web app's index.html ({}) cannot be read; serving the minimal SEO page", indexPath);
            return null;
        }
    }
}
