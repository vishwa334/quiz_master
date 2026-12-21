package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.learning.LearningItemRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.PublicQuizRepository;
import com.project.quizmasterbackend.support.SeoHtml;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/**
 * sitemap.xml and robots.txt. The sitemap lists the home page, explore, the static public pages, every public quiz, every
 * live public learning item and every active creator page (lastmod as YYYY-MM-DD), never a draft, private or suspended one. Rows are read in batches of 1000 by
 * id and capped so the file stays under the 50,000-URL limit of the sitemap protocol.
 */
@Service
public class SitemapService {

    static final int BATCH = 1000;
    static final int MAX_URLS = 50_000;
    static final List<String> STATIC_PAGES = List.of("/", "/explore", "/about", "/pricing", "/contact", "/terms", "/privacy",
            "/refund-policy", "/become-a-creator", "/college-registration", "/learn", "/learn/tutorials", "/learn/blogs", "/learn/notes");

    private final PublicQuizRepository quizzes;
    private final OrganisationRepository organisations;
    private final LearningItemRepository learning;
    private final String baseUrl;

    @org.springframework.beans.factory.annotation.Autowired
    public SitemapService(PublicQuizRepository quizzes, OrganisationRepository organisations, LearningItemRepository learning,
                          @Value("${app.public-base-url:http://localhost:3000}") String baseUrl) {
        this.quizzes = quizzes;
        this.organisations = organisations;
        this.learning = learning;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    /** Without learning content (the sitemap's page list and escaping are tested on their own). */
    SitemapService(PublicQuizRepository quizzes, OrganisationRepository organisations, String baseUrl) {
        this(quizzes, organisations, null, baseUrl);
    }

    @Transactional(readOnly = true)
    public String xml() {
        StringBuilder x = new StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">\n");
        int count = 0;
        for (String p : STATIC_PAGES) {
            url(x, p, null);
            count++;
        }
        long cursor = Long.MAX_VALUE;
        while (count < MAX_URLS) {
            List<Object[]> rows = quizzes.sitemapRows(cursor, PageRequest.of(0, Math.min(BATCH, MAX_URLS - count)));
            if (rows.isEmpty()) break;
            for (Object[] r : rows) {
                url(x, "/quiz/" + r[1], (Instant) r[2]);
                cursor = (Long) r[0];
                count++;
            }
        }
        cursor = Long.MAX_VALUE;
        while (count < MAX_URLS) {
            List<Object[]> rows = organisations.sitemapCreators(cursor, PageRequest.of(0, Math.min(BATCH, MAX_URLS - count)));
            if (rows.isEmpty()) break;
            for (Object[] r : rows) {
                url(x, "/creator/" + r[1], (Instant) r[2]);
                cursor = (Long) r[0];
                count++;
            }
        }
        cursor = Long.MAX_VALUE;
        while (learning != null && count < MAX_URLS) {
            List<Object[]> rows = learning.sitemapRows(cursor, PageRequest.of(0, Math.min(BATCH, MAX_URLS - count)));
            if (rows.isEmpty()) break;
            for (Object[] r : rows) {
                url(x, "/learn/" + ((com.project.quizmasterbackend.learning.LearningKind) r[1]).word() + "/" + r[2], (Instant) r[3]);
                cursor = (Long) r[0];
                count++;
            }
        }
        return x.append("</urlset>\n").toString();
    }

    public String robots() {
        return "User-agent: *\nAllow: /\nDisallow: /api/\nDisallow: /admin\nDisallow: /college\nDisallow: /manage\n"
                + "Sitemap: " + baseUrl + "/sitemap.xml\n";
    }

    private void url(StringBuilder x, String path, Instant lastModified) {
        x.append("  <url><loc>").append(SeoHtml.escape(baseUrl + path)).append("</loc>");
        if (lastModified != null) x.append("<lastmod>").append(lastModified.atZone(ZoneOffset.UTC).toLocalDate()).append("</lastmod>");
        x.append("</url>\n");
    }
}
