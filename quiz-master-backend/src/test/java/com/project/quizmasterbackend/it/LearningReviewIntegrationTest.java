package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 12, the review side, on the real PostgreSQL schema "it_test" with real JWTs: a creator's public blog goes through the admin's review
 * (submit, approve, reject), is then readable logged out and in the sitemap and the search-engine page; an edit of a published item waits
 * in a revision while the live version stays; take-down and restore; the emails are queued once; the admin settings.
 */
@Tag("integration")
@SpringBootTest(properties = {
        "spring.datasource.url=${DB_URL:jdbc:postgresql://localhost:5432/quizmaster}?currentSchema=it_test",
        "spring.flyway.schemas=it_test",
        "spring.flyway.clean-disabled=false",
        "spring.flyway.clean-on-validation-error=false",
        "app.bootstrap.admin-username=",
        "app.public-base-url=https://quiz.example",
        "app.frontend.index-path=target/learning-seo-index.html",
        "app.learning.home-cache-seconds=0"
})
@AutoConfigureMockMvc
class LearningReviewIntegrationTest extends LearningTestBase {

    static final Path INDEX = Path.of("target/learning-seo-index.html");

    static {
        try {
            Files.createDirectories(INDEX.getParent());
            Files.writeString(INDEX, "<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"utf-8\" /><title>Quiz Master</title></head><body><div id=\"root\"></div></body></html>",
                    StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    String page(String path, int status) throws Exception {
        MockHttpServletResponse res = raw(null, path);
        assertThat(res.getStatus()).as("GET %s", path).isEqualTo(status);
        return res.getContentAsString(StandardCharsets.UTF_8);
    }

    @Test
    void aCreatorsPublicBlogGoesThroughReviewAndThenReadsLoggedOut() throws Exception {
        Creator c = newCreator();
        String title = "Review flow " + uniq("t");
        Map<String, Object> b = body("BLOG", title);
        b.put("bodyHtml", "<p>Good <b>text</b></p><script>alert(1)</script><img src=\"x\" onerror=\"alert(2)\"><a href=\"javascript:alert(3)\">bad</a>");
        JsonNode created = post(c.token(), "/api/learning/items", b, 200);
        long id = created.get("id").asLong();
        String slug = created.get("slug").asText();
        assertThat(created.get("status").asText()).isEqualTo("DRAFT");
        assertThat(created.get("visibility").asText()).isEqualTo("PUBLIC");
        assertThat(created.get("ownerType").asText()).isEqualTo("CREATOR");
        assertThat(created.get("needsReview").asBoolean()).isTrue();
        assertThat(created.get("bodyHtml").asText()).doesNotContain("script").doesNotContain("onerror").doesNotContain("javascript:").contains("<b>text</b>");
        assertThat(created.get("allowedActions").toString()).contains("SUBMIT").doesNotContain("PUBLISH\"");

        // a draft is not public, and a creator cannot publish public content without review
        get(null, "/api/public/learning/blog/" + slug, 404);
        assertThat(code(act(c.token(), id, "publish", 409))).isEqualTo("REVIEW_REQUIRED");
        assertThat(code(act(c.token(), id, "unpublish", 409))).isEqualTo("INVALID_STATUS");

        // submit: IN_REVIEW, the admin is emailed once, the item is in the queue, and cannot be edited meanwhile
        int mailsBefore = mails("learning-submitted", adminEmail());
        JsonNode submitted = act(c.token(), id, "submit", 200);
        assertThat(submitted.get("status").asText()).isEqualTo("IN_REVIEW");
        assertThat(mails("learning-submitted", adminEmail()) - mailsBefore).isEqualTo(1);
        assertThat(code(act(c.token(), id, "submit", 409))).isEqualTo("INVALID_STATUS");
        assertThat(code(put(c.token(), "/api/learning/items/" + id, body("BLOG", title), 409))).isEqualTo("ITEM_NOT_EDITABLE");
        get(null, "/api/public/learning/blog/" + slug, 404);
        boolean queued = false;
        String cursor = null;
        do {
            JsonNode q = get(adminToken, "/api/admin/learning/review?limit=50" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            for (JsonNode r : q.get("items")) if (r.get("itemId").asLong() == id) {
                queued = true;
                assertThat(r.get("type").asText()).isEqualTo("NEW");
                assertThat(r.get("title").asText()).isEqualTo(title);
            }
            cursor = q.path("nextCursor").isNull() ? null : q.path("nextCursor").asText();
        } while (!queued && cursor != null);
        assertThat(queued).isTrue();

        // only the platform admin decides
        post(c.token(), "/api/admin/learning/" + id + "/approve", null, 403);
        post(null, "/api/admin/learning/" + id + "/approve", null, 401);
        JsonNode approved = post(adminToken, "/api/admin/learning/" + id + "/approve", null, 200);
        assertThat(approved.get("status").asText()).isEqualTo("PUBLISHED");
        String creatorEmail = jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId());
        assertThat(count("select count(*) from email_outbox where template = 'learning-approved' and to_address = ?", creatorEmail)).isEqualTo(1);
        assertThat(code(post(adminToken, "/api/admin/learning/" + id + "/approve", null, 409))).isEqualTo("NOT_IN_REVIEW");
        assertThat(count("select count(*) from email_outbox where template = 'learning-approved' and to_address = ?", creatorEmail)).as("queued once").isEqualTo(1);

        // logged out: the detail, the list, the search-engine page, the sitemap
        JsonNode read = get(null, "/api/public/learning/blog/" + slug, 200);
        assertThat(read.at("/card/title").asText()).isEqualTo(title);
        assertThat(read.get("bodyHtml").asText()).contains("Good").doesNotContain("script").doesNotContain("onerror");
        assertThat(ids(get(null, "/api/public/learning?kind=blog&limit=50", 200), "slug")).contains(slug);
        String html = page("/learn/blog/" + slug, 200);
        assertThat(html).contains("<title>" + title + " | Quiz Master</title>").contains("https://quiz.example/learn/blog/" + slug).contains("BlogPosting");
        assertThat(page("/sitemap.xml", 200)).contains("https://quiz.example/learn/blog/" + slug);
        page("/learn/blog/no-such-item-" + run, 404);
        page("/learn/tutorial/" + slug, 404);

        // the whole life is audited
        assertThat(count("select count(*) from audit_log where target_type = 'LEARNING_ITEM' and target_id = ?", id)).isGreaterThanOrEqualTo(3);
    }

    @Test
    void aRejectionNeedsAReasonAndTheAuthorCanFixAndResubmit() throws Exception {
        Creator c = newCreator();
        long id = create(c.token(), "TUTORIAL", "Reject me " + uniq("t"));
        String creatorEmail = jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId());
        act(c.token(), id, "submit", 200);

        assertThat(code(post(adminToken, "/api/admin/learning/" + id + "/reject", Map.of(), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(adminToken, "/api/admin/learning/" + id + "/reject", Map.of("reason", " "), 400))).isEqualTo("VALIDATION_FAILED");
        post(c.token(), "/api/admin/learning/" + id + "/reject", Map.of("reason", "x"), 403);
        JsonNode rejected = post(adminToken, "/api/admin/learning/" + id + "/reject", Map.of("reason", "Too thin, add examples"), 200);
        assertThat(rejected.get("status").asText()).isEqualTo("REJECTED");
        assertThat(count("select count(*) from email_outbox where template = 'learning-rejected' and to_address = ?", creatorEmail)).isEqualTo(1);

        JsonNode mine = get(c.token(), "/api/learning/items/" + id, 200);
        assertThat(mine.get("reviewNote").asText()).isEqualTo("Too thin, add examples");
        assertThat(mine.get("allowedActions").toString()).contains("MOVE_TO_DRAFT");
        // editing a rejected item reopens it as a draft; it can then be submitted again
        JsonNode edited = put(c.token(), "/api/learning/items/" + id, body("TUTORIAL", "Reject me again " + uniq("t")), 200);
        assertThat(edited.get("status").asText()).isEqualTo("DRAFT");
        assertThat(act(c.token(), id, "submit", 200).get("status").asText()).isEqualTo("IN_REVIEW");
        // the author can withdraw a submission
        assertThat(act(c.token(), id, "draft", 200).get("status").asText()).isEqualTo("DRAFT");
        assertThat(status(id)).isEqualTo("DRAFT");
    }

    @Test
    void anEditOfAPublishedPublicItemWaitsInARevisionWhileTheLiveVersionStays() throws Exception {
        Creator c = newCreator();
        String title = "Live title " + uniq("t");
        long id = publishedBlog(c, title);
        String slug = slugOf(id);
        String creatorEmail = jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId());

        // the edit changes the title and body: the live version does not move
        int mailsBefore = mails("learning-submitted", adminEmail());
        Map<String, Object> edit = body("BLOG", "Edited title " + uniq("t"));
        edit.put("bodyHtml", "<p>Brand new body text</p>");
        JsonNode view = put(c.token(), "/api/learning/items/" + id, edit, 200);
        assertThat(view.get("status").asText()).isEqualTo("PUBLISHED");
        assertThat(view.get("title").asText()).isEqualTo(title);
        assertThat(view.at("/pendingRevision/title").asText()).isEqualTo(edit.get("title"));
        assertThat(view.get("allowedActions").toString()).contains("DISCARD_REVISION");
        assertThat(get(null, "/api/public/learning/blog/" + slug, 200).at("/card/title").asText()).isEqualTo(title);
        assertThat(mails("learning-submitted", adminEmail()) - mailsBefore).isEqualTo(1);

        // it shows in the queue as a REVISION; a second save updates the same revision (no second one)
        edit.put("bodyHtml", "<p>Brand new body text, second save</p>");
        put(c.token(), "/api/learning/items/" + id, edit, 200);
        assertThat(count("select count(*) from learning_item_revision where item_id = ? and status = 'PENDING'", id)).isEqualTo(1);
        JsonNode queue = get(adminToken, "/api/admin/learning/review?limit=50", 200);
        boolean found = false;
        String cursor = queue.path("nextCursor").isNull() ? null : queue.path("nextCursor").asText();
        while (true) {
            for (JsonNode r : queue.get("items")) if (r.get("itemId").asLong() == id) {
                found = true;
                assertThat(r.get("type").asText()).isEqualTo("REVISION");
            }
            if (found || cursor == null) break;
            queue = get(adminToken, "/api/admin/learning/review?limit=50&cursor=" + cursor, 200);
            cursor = queue.path("nextCursor").isNull() ? null : queue.path("nextCursor").asText();
        }
        assertThat(found).isTrue();

        // reject the edit: the live version stays and the author sees why
        post(adminToken, "/api/admin/learning/" + id + "/reject", Map.of("reason", "Not accurate"), 200);
        assertThat(status(id)).isEqualTo("PUBLISHED");
        JsonNode after = get(c.token(), "/api/learning/items/" + id, 200);
        assertThat(after.get("pendingRevision").isNull()).isTrue();
        assertThat(after.get("revisionRejectedNote").asText()).isEqualTo("Not accurate");
        assertThat(get(null, "/api/public/learning/blog/" + slug, 200).at("/card/title").asText()).isEqualTo(title);
        assertThat(count("select count(*) from email_outbox where template = 'learning-rejected' and to_address = ?", creatorEmail)).isEqualTo(1);

        // edit again, approve: the live version is replaced, the link stays
        edit.put("title", "Approved new title " + uniq("t"));
        put(c.token(), "/api/learning/items/" + id, edit, 200);
        post(adminToken, "/api/admin/learning/" + id + "/approve", null, 200);
        JsonNode live = get(null, "/api/public/learning/blog/" + slug, 200);
        assertThat(live.at("/card/title").asText()).isEqualTo(edit.get("title"));
        assertThat(live.get("bodyHtml").asText()).contains("second save");
        assertThat(slugOf(id)).isEqualTo(slug);
        assertThat(get(c.token(), "/api/learning/items/" + id, 200).get("pendingRevision").isNull()).isTrue();

        // the author can withdraw a pending edit; a change that is not title/summary/body applies at once
        edit.put("title", "Withdrawn title " + uniq("t"));
        put(c.token(), "/api/learning/items/" + id, edit, 200);
        assertThat(act(c.token(), id, "revision/discard", 200).get("pendingRevision").isNull()).isTrue();
        assertThat(code(act(c.token(), id, "revision/discard", 409))).isEqualTo("NO_PENDING_REVISION");
        Map<String, Object> tagsOnly = body("BLOG", live.at("/card/title").asText());
        tagsOnly.put("bodyHtml", live.get("bodyHtml").asText());
        tagsOnly.put("summary", live.at("/card/summary").asText(null));
        tagsOnly.put("tags", java.util.List.of("Algebra", "algebra", "maths"));
        JsonNode tagged = put(c.token(), "/api/learning/items/" + id, tagsOnly, 200);
        assertThat(tagged.get("pendingRevision").isNull()).isTrue();
        assertThat(tagged.get("tags")).hasSize(2);

        // unpublishing with a pending edit moves the edit into the item
        edit.put("title", "Kept when unpublished " + uniq("t"));
        put(c.token(), "/api/learning/items/" + id, edit, 200);
        JsonNode unpublished = act(c.token(), id, "unpublish", 200);
        assertThat(unpublished.get("status").asText()).isEqualTo("UNPUBLISHED");
        assertThat(unpublished.get("title").asText()).isEqualTo(edit.get("title"));
        assertThat(unpublished.get("pendingRevision").isNull()).isTrue();
        get(null, "/api/public/learning/blog/" + slug, 404);
        // public content is reviewed again when it comes back
        assertThat(code(act(c.token(), id, "publish", 409))).isEqualTo("REVIEW_REQUIRED");
        assertThat(act(c.token(), id, "submit", 200).get("status").asText()).isEqualTo("IN_REVIEW");
    }

    @Test
    void takeDownHidesAnItemAtOnceAndRestoreBringsItBack() throws Exception {
        Creator c = newCreator();
        long id = publishedBlog(c, "Take me down " + uniq("t"));
        String slug = slugOf(id);
        String creatorEmail = jdbc.queryForObject("select email from users where user_id = ?", String.class, c.userId());
        get(null, "/api/public/learning/blog/" + slug, 200);

        post(c.token(), "/api/admin/learning/" + id + "/take-down", Map.of("reason", "x"), 403);
        assertThat(code(post(adminToken, "/api/admin/learning/" + id + "/take-down", Map.of(), 400))).isEqualTo("VALIDATION_FAILED");
        JsonNode down = post(adminToken, "/api/admin/learning/" + id + "/take-down", Map.of("reason", "Copied from another site"), 200);
        assertThat(down.get("status").asText()).isEqualTo("TAKEN_DOWN");
        assertThat(down.get("allowedActions").toString()).contains("RESTORE");
        get(null, "/api/public/learning/blog/" + slug, 404);
        assertThat(ids(get(null, "/api/public/learning?kind=blog&limit=50", 200), "slug")).doesNotContain(slug);
        assertThat(count("select count(*) from email_outbox where template = 'learning-taken-down' and to_address = ?", creatorEmail)).isEqualTo(1);
        assertThat(code(post(adminToken, "/api/admin/learning/" + id + "/take-down", Map.of("reason", "again"), 409))).isEqualTo("INVALID_STATUS");
        // the author cannot archive, edit or republish it
        assertThat(code(act(c.token(), id, "archive", 409))).isEqualTo("TAKEN_DOWN");
        assertThat(code(put(c.token(), "/api/learning/items/" + id, body("BLOG", "x title"), 409))).isEqualTo("ITEM_NOT_EDITABLE");
        assertThat(get(c.token(), "/api/learning/items/" + id, 200).get("takenDownReason").asText()).isEqualTo("Copied from another site");
        assertThat(page("/sitemap.xml", 200)).doesNotContain("/learn/blog/" + slug);

        JsonNode back = post(adminToken, "/api/admin/learning/" + id + "/restore", null, 200);
        assertThat(back.get("status").asText()).isEqualTo("PUBLISHED");
        get(null, "/api/public/learning/blog/" + slug, 200);
        assertThat(code(post(adminToken, "/api/admin/learning/" + id + "/restore", null, 409))).isEqualTo("INVALID_STATUS");
    }

    @Test
    void theAdminSettingsDefaultToTheOwnersDecisionsAndSwitchingReviewOffPublishesDirectly() throws Exception {
        JsonNode s = get(adminToken, "/api/admin/learning/settings", 200);
        assertThat(s.get("requireReviewForPublic").asBoolean()).isTrue();
        assertThat(s.get("requireLoginForNoteDownload").asBoolean()).isFalse();
        assertThat(s.get("learningNoteMaxMb").asInt()).isEqualTo(20);
        assertThat(s.get("collegeMediaQuotaMb").asInt()).isEqualTo(500);
        Creator c = newCreator();
        get(c.token(), "/api/admin/learning/settings", 403);
        put(c.token(), "/api/admin/learning/settings", s, 403);
        Map<String, Object> bad = new HashMap<>(Map.of("requireReviewForPublic", true, "requireLoginForNoteDownload", false, "learningNoteMaxMb", 0, "collegeMediaQuotaMb", 500));
        assertThat(code(put(adminToken, "/api/admin/learning/settings", bad, 400))).isEqualTo("VALIDATION_FAILED");
        bad.put("learningNoteMaxMb", 21);
        put(adminToken, "/api/admin/learning/settings", bad, 400);
        bad.put("learningNoteMaxMb", 20);
        bad.put("collegeMediaQuotaMb", 0);
        put(adminToken, "/api/admin/learning/settings", bad, 400);

        try {
            put(adminToken, "/api/admin/learning/settings", Map.of("requireReviewForPublic", false, "requireLoginForNoteDownload", false, "learningNoteMaxMb", 20, "collegeMediaQuotaMb", 500), 200);
            long id = create(c.token(), "BLOG", "No review needed " + uniq("t"));
            JsonNode created = get(c.token(), "/api/learning/items/" + id, 200);
            assertThat(created.get("needsReview").asBoolean()).isFalse();
            assertThat(act(c.token(), id, "publish", 200).get("status").asText()).isEqualTo("PUBLISHED");
            get(null, "/api/public/learning/blog/" + slugOf(id), 200);
            // edits go live at once while review is off
            Map<String, Object> edit = body("BLOG", "Changed live " + uniq("t"));
            JsonNode edited = put(c.token(), "/api/learning/items/" + id, edit, 200);
            assertThat(edited.get("title").asText()).isEqualTo(edit.get("title"));
            assertThat(edited.get("pendingRevision").isNull()).isTrue();
        } finally {
            put(adminToken, "/api/admin/learning/settings", Map.of("requireReviewForPublic", true, "requireLoginForNoteDownload", false, "learningNoteMaxMb", 20, "collegeMediaQuotaMb", 500), 200);
        }
        assertThat(get(adminToken, "/api/admin/learning/settings", 200).get("requireReviewForPublic").asBoolean()).isTrue();
        assertThat(count("select count(*) from audit_log where action = 'LEARNING_SETTINGS_UPDATED'")).isGreaterThanOrEqualTo(2);
    }

    @Test
    void theAdminListFiltersEveryItem() throws Exception {
        Creator c = newCreator();
        long blog = create(c.token(), "BLOG", "Admin list blog " + uniq("t"));
        long note = create(c.token(), "NOTE", "Admin list note " + uniq("t"));
        JsonNode all = get(adminToken, "/api/admin/learning/items?organisationId=" + c.orgId() + "&limit=50", 200);
        assertThat(idsOf(all)).containsExactlyInAnyOrder(blog, note);
        assertThat(idsOf(get(adminToken, "/api/admin/learning/items?organisationId=" + c.orgId() + "&kind=NOTE", 200))).containsExactly(note);
        assertThat(idsOf(get(adminToken, "/api/admin/learning/items?organisationId=" + c.orgId() + "&status=IN_REVIEW", 200))).isEmpty();
        assertThat(idsOf(get(adminToken, "/api/admin/learning/items?ownerType=CREATOR&limit=50", 200))).contains(blog, note);
        JsonNode one = get(adminToken, "/api/admin/learning/items/" + blog, 200);
        assertThat(one.get("ownerName").asText()).startsWith("Creator ");
        get(c.token(), "/api/admin/learning/items", 403);
        get(adminToken, "/api/admin/learning/items?limit=101", 400);
        get(adminToken, "/api/admin/learning/items/987654321", 404);
        // cursor paging, newest first, no repeats
        JsonNode first = get(adminToken, "/api/admin/learning/items?organisationId=" + c.orgId() + "&limit=1", 200);
        JsonNode second = get(adminToken, "/api/admin/learning/items?organisationId=" + c.orgId() + "&limit=1&cursor=" + first.get("nextCursor").asLong(), 200);
        assertThat(idsOf(first)).containsExactly(note);
        assertThat(idsOf(second)).containsExactly(blog);
        assertThat(second.get("nextCursor").isNull()).isTrue();
    }
}
