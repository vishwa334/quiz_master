package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 12, who may write and who may read: the role x visibility matrix on the real PostgreSQL schema "it_test" with real JWTs. A
 * creator, a college admin, a teacher (limited to their own departments), a student, a member of another college, a plain user and a
 * visitor each create, publish and read content; what a reader may not see is the same 404 as what does not exist. Also the PDF notes
 * (type, size, replace, download counting and ranges), search, slugs and their history, view counting, college media and its quota,
 * question images for college staff, and the public pages.
 */
class LearningAccessIntegrationTest extends LearningTestBase {

    List<String> slugs(JsonNode page) {
        return ids(page, "slug");
    }

    /** A published college item: the college admin publishes directly (no review). */
    long collegeItem(String token, String kind, String title, String visibility, List<Long> departments) throws Exception {
        Map<String, Object> b = body(kind, title);
        b.put("visibility", visibility);
        if (departments != null) b.put("departmentIds", departments);
        long id = post(token, "/api/learning/items", b, 200).get("id").asLong();
        return id;
    }

    // ------------------------------------------------------------------ who may write

    @Test
    void onlyAuthorsReachTheStudioAndEachKindOfAuthorGetsItsOwnChoices() throws Exception {
        College c = newCollege();
        Member teacher = member(c, "TEACHER");
        Member student = member(c, "STUDENT");
        Creator creator = newCreator();
        Person plain = registerUser();

        get(null, "/api/learning/items", 401);
        get(plain.token(), "/api/learning/items", 403);
        get(student.token(), "/api/learning/items", 403);
        post(student.token(), "/api/learning/items", body("BLOG", "Student blog"), 403);
        post(plain.token(), "/api/learning/items", body("BLOG", "Plain blog"), 403);
        get(creator.token(), "/api/learning/items", 200);
        get(teacher.token(), "/api/learning/items", 200);
        get(c.admin().token(), "/api/learning/items", 200);
        get(adminToken, "/api/learning/items", 200);

        // creator and platform: public only
        JsonNode mine = post(creator.token(), "/api/learning/items", body("TUTORIAL", "Creator tutorial " + uniq("t")), 200);
        assertThat(mine.get("allowedVisibility").toString()).isEqualTo("[\"PUBLIC\"]");
        Map<String, Object> asCollege = body("BLOG", "x " + uniq("t"));
        asCollege.put("visibility", "COLLEGE");
        assertThat(code(post(creator.token(), "/api/learning/items", asCollege, 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(post(adminToken, "/api/learning/items", body("BLOG", "Platform blog " + uniq("t")), 200).get("ownerType").asText()).isEqualTo("PLATFORM");
        assertThat(post(adminToken, "/api/learning/items", body("BLOG", "Platform blog " + uniq("t")), 200).get("needsReview").asBoolean()).isFalse();

        // a college has no public visibility; the admin chooses college or departments, a teacher departments only
        Map<String, Object> pub = body("BLOG", "Public from college " + uniq("t"));
        pub.put("visibility", "PUBLIC");
        assertThat(code(post(c.admin().token(), "/api/learning/items", pub, 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(teacher.token(), "/api/learning/items", pub, 400))).isEqualTo("VALIDATION_FAILED");
        JsonNode adminItem = post(c.admin().token(), "/api/learning/items", body("BLOG", "College blog " + uniq("t")), 200);
        assertThat(adminItem.get("visibility").asText()).isEqualTo("COLLEGE");
        assertThat(adminItem.get("ownerType").asText()).isEqualTo("COLLEGE");
        assertThat(adminItem.get("needsReview").asBoolean()).isFalse();
        assertThat(adminItem.get("allowedVisibility").toString()).contains("COLLEGE").contains("DEPARTMENT");
        JsonNode teacherItem = post(teacher.token(), "/api/learning/items", body("BLOG", "Teacher blog " + uniq("t")), 200);
        assertThat(teacherItem.get("visibility").asText()).isEqualTo("DEPARTMENT");
        assertThat(teacherItem.get("allowedVisibility").toString()).isEqualTo("[\"DEPARTMENT\"]");
        Map<String, Object> teacherCollege = body("BLOG", "Teacher college " + uniq("t"));
        teacherCollege.put("visibility", "COLLEGE");
        post(teacher.token(), "/api/learning/items", teacherCollege, 400);

        // bad input is reported per field
        JsonNode bad = post(creator.token(), "/api/learning/items", Map.of("kind", "BLOG", "title", " "), 400);
        assertThat(bad.at("/error/fields/title").isTextual()).isTrue();
        post(creator.token(), "/api/learning/items", Map.of("title", "no kind"), 400);
        Map<String, Object> badVideo = body("TUTORIAL", "Video " + uniq("t"));
        badVideo.put("videoUrl", "https://evil.example/x");
        assertThat(post(creator.token(), "/api/learning/items", badVideo, 400).at("/error/fields/videoUrl").isTextual()).isTrue();
        Map<String, Object> goodVideo = body("TUTORIAL", "Video " + uniq("t"));
        goodVideo.put("videoUrl", "https://youtu.be/dQw4w9WgXcQ");
        assertThat(post(creator.token(), "/api/learning/items", goodVideo, 200).get("videoUrl").asText()).isEqualTo("https://www.youtube.com/embed/dQw4w9WgXcQ");
        Map<String, Object> badCategory = body("BLOG", "Cat " + uniq("t"));
        badCategory.put("categoryId", 987654321L);
        post(creator.token(), "/api/learning/items", badCategory, 400);
    }

    @Test
    void aTeacherIsLimitedToTheirOwnDepartmentsAndToTheirOwnItems() throws Exception {
        College c = newCollege();
        long d1 = dept(c, "Maths"), d2 = dept(c, "Physics");
        Member t1 = member(c, "TEACHER", d1);
        Member t1b = member(c, "TEACHER", d1);
        Member t2 = member(c, "TEACHER", d2);

        Map<String, Object> ok = body("BLOG", "Maths blog " + uniq("t"));
        ok.put("departmentIds", List.of(d1));
        JsonNode created = post(t1.token(), "/api/learning/items", ok, 200);
        long id = created.get("id").asLong();
        assertThat(created.get("departments").get(0).get("id").asLong()).isEqualTo(d1);

        Map<String, Object> other = body("BLOG", "Physics by maths teacher " + uniq("t"));
        other.put("departmentIds", List.of(d2));
        assertThat(code(post(t1.token(), "/api/learning/items", other, 400))).isEqualTo("VALIDATION_FAILED");
        Map<String, Object> both = body("BLOG", "Both " + uniq("t"));
        both.put("departmentIds", List.of(d1, d2));
        post(t1.token(), "/api/learning/items", both, 400);
        other.put("departmentIds", List.of(987654321L));
        post(t1.token(), "/api/learning/items", other, 400);
        // a department of another college is never accepted, not even by the college admin
        College other2 = newCollege();
        long foreign = dept(other2, "Foreign");
        Map<String, Object> f = body("BLOG", "Foreign dept " + uniq("t"));
        f.put("visibility", "DEPARTMENT");
        f.put("departmentIds", List.of(foreign));
        post(c.admin().token(), "/api/learning/items", f, 400);

        // department content needs a department before it can be published
        Map<String, Object> none = body("BLOG", "No dept " + uniq("t"));
        long noDept = post(t1.token(), "/api/learning/items", none, 200).get("id").asLong();
        assertThat(post(t1.token(), "/api/learning/items/" + noDept + "/publish", null, 400).at("/error/fields/departmentIds").isTextual()).isTrue();
        // ... and a teacher publishes straight away (no review for college content)
        assertThat(act(t1.token(), id, "publish", 200).get("status").asText()).isEqualTo("PUBLISHED");

        // other teachers, other colleges and other workspaces do not see, edit or delete it: 404
        for (String tok : List.of(t1b.token(), t2.token(), other2.admin().token())) {
            get(tok, "/api/learning/items/" + id, 404);
            put(tok, "/api/learning/items/" + id, body("BLOG", "Hijack"), 404);
            act(tok, id, "unpublish", 404);
            delete(tok, "/api/learning/items/" + id, 404);
        }
        assertThat(idsOf(get(t1b.token(), "/api/learning/items?limit=100", 200))).doesNotContain(id);
        // the college admin manages every item of the college
        assertThat(get(c.admin().token(), "/api/learning/items/" + id, 200).get("id").asLong()).isEqualTo(id);
        assertThat(idsOf(get(c.admin().token(), "/api/learning/items?limit=100", 200))).contains(id, noDept);
        assertThat(act(c.admin().token(), id, "unpublish", 200).get("status").asText()).isEqualTo("UNPUBLISHED");
        // the teacher's own list is theirs only
        assertThat(idsOf(get(t1.token(), "/api/learning/items?limit=100", 200))).containsExactlyInAnyOrder(id, noDept);
    }

    // ------------------------------------------------------------------ who may read

    @Test
    void theReadingMatrixShowsEachReaderOnlyWhatIsTheirs() throws Exception {
        College c = newCollege();
        College other = newCollege();
        long d1 = dept(c, "Maths"), d2 = dept(c, "Physics");
        Member studentD1 = member(c, "STUDENT", d1);
        Member studentD2 = member(c, "STUDENT", d2);
        Member teacherD1 = member(c, "TEACHER", d1);
        Creator creator = newCreator();
        Person plain = registerUser();

        String tag = "mx" + run;
        long publicItem = publishedBlog(creator, "Matrix public " + tag);
        long collegeItem = collegeItem(c.admin().token(), "BLOG", "Matrix college " + tag, "COLLEGE", null);
        long dept1 = collegeItem(c.admin().token(), "BLOG", "Matrix dept one " + tag, "DEPARTMENT", List.of(d1));
        long dept2 = collegeItem(c.admin().token(), "TUTORIAL", "Matrix dept two " + tag, "DEPARTMENT", List.of(d2));
        long draft = collegeItem(c.admin().token(), "BLOG", "Matrix draft " + tag, "COLLEGE", null);
        for (long id : new long[]{collegeItem, dept1, dept2}) act(c.admin().token(), id, "publish", 200);
        String sPublic = slugOf(publicItem), sCollege = slugOf(collegeItem), sDept1 = slugOf(dept1), sDept2 = slugOf(dept2), sDraft = slugOf(draft);

        // reader -> what they can open (200) or not (404, the same body as a missing item)
        record Reader(String name, String token, boolean college, boolean d1, boolean d2) {}
        List<Reader> readers = List.of(
                new Reader("visitor", null, false, false, false),
                new Reader("plain user", plain.token(), false, false, false),
                new Reader("creator", creator.token(), false, false, false),
                new Reader("other college admin", other.admin().token(), false, false, false),
                new Reader("student d1", studentD1.token(), true, true, false),
                new Reader("student d2", studentD2.token(), true, false, true),
                new Reader("teacher d1", teacherD1.token(), true, true, false),
                new Reader("college admin", c.admin().token(), true, true, true));
        for (Reader r : readers) {
            get(r.token(), "/api/public/learning/blog/" + sPublic, 200);
            get(r.token(), "/api/public/learning/blog/" + sCollege, r.college() ? 200 : 404);
            get(r.token(), "/api/public/learning/blog/" + sDept1, r.d1() ? 200 : 404);
            get(r.token(), "/api/public/learning/tutorial/" + sDept2, r.d2() ? 200 : 404);
            get(r.token(), "/api/public/learning/blog/" + sDraft, 404);
            JsonNode missing = get(r.token(), "/api/public/learning/blog/not-there-" + run, 404);
            JsonNode hidden = get(r.token(), "/api/public/learning/blog/" + (r.college() ? sDraft : sCollege), 404);
            assertThat(hidden).as(r.name()).isEqualTo(missing);
            // the kind is part of the link
            get(r.token(), "/api/public/learning/tutorial/" + sPublic, 404);
        }
        // closed content is never cached by shared caches
        MockHttpServletResponse res = raw(studentD1.token(), "/api/public/learning/blog/" + sCollege);
        assertThat(res.getHeader("Cache-Control")).contains("no-store");
        assertThat(raw(null, "/api/public/learning/blog/" + sPublic).getHeader("Cache-Control")).contains("public");

        // the public list never shows closed content, even to signed-in members; the feed adds what is theirs
        for (Reader r : readers) {
            assertThat(slugs(get(r.token(), "/api/public/learning?q=" + tag + "&limit=50", 200))).as(r.name()).containsExactly(sPublic);
        }
        get(null, "/api/learning/feed", 401);
        assertThat(slugs(get(studentD1.token(), "/api/learning/feed?q=" + tag, 200))).containsExactlyInAnyOrder(sPublic, sCollege, sDept1);
        assertThat(slugs(get(studentD2.token(), "/api/learning/feed?q=" + tag, 200))).containsExactlyInAnyOrder(sPublic, sCollege, sDept2);
        assertThat(slugs(get(c.admin().token(), "/api/learning/feed?q=" + tag, 200))).containsExactlyInAnyOrder(sPublic, sCollege, sDept1, sDept2);
        assertThat(slugs(get(plain.token(), "/api/learning/feed?q=" + tag, 200))).containsExactly(sPublic);
        assertThat(slugs(get(other.admin().token(), "/api/learning/feed?q=" + tag, 200))).containsExactly(sPublic);

        // unpublishing, archiving or suspending the owner closes the item for everyone at once
        act(c.admin().token(), collegeItem, "unpublish", 200);
        get(studentD1.token(), "/api/public/learning/blog/" + sCollege, 404);
        assertThat(slugs(get(studentD1.token(), "/api/learning/feed?q=" + tag, 200))).containsExactlyInAnyOrder(sPublic, sDept1);
        jdbc.update("update organisation set status = 'SUSPENDED' where id = ?", c.id());
        try {
            get(studentD1.token(), "/api/public/learning/blog/" + sDept1, 404);
            assertThat(slugs(get(null, "/api/public/learning?q=" + tag, 200))).containsExactly(sPublic);
        } finally {
            jdbc.update("update organisation set status = 'ACTIVE' where id = ?", c.id());
        }
        get(studentD1.token(), "/api/public/learning/blog/" + sDept1, 200);
    }

    @Test
    void listsPageByCursorAndRejectBadParameters() throws Exception {
        String tag = "pg" + run;
        List<Long> made = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            long id = create(adminToken, "BLOG", "Paging item " + tag + " n" + i);
            act(adminToken, id, "publish", 200);
            made.add(id);
        }
        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode page = get(null, "/api/public/learning?q=" + tag + "&limit=2" + (cursor == null ? "" : "&cursor=" + cursor), 200);
            assertThat(page.get("items").size()).isLessThanOrEqualTo(2);
            seen.addAll(slugs(page));
            cursor = page.get("nextCursor").isNull() ? null : page.get("nextCursor").asText();
            pages++;
        } while (cursor != null && pages < 10);
        assertThat(seen).hasSize(5).doesNotHaveDuplicates();
        // newest first
        assertThat(seen.get(0)).isEqualTo(slugOf(made.get(4)));

        get(null, "/api/public/learning?limit=0", 400);
        get(null, "/api/public/learning?limit=51", 400);
        get(null, "/api/public/learning?kind=video", 400);
        get(null, "/api/public/learning?sort=best", 400);
        get(null, "/api/public/learning?cursor=junk", 400);
        get(null, "/api/public/learning?sort=popular&cursor=L.1.2", 400);
        assertThat(get(null, "/api/public/learning?q=" + "x".repeat(300), 200).get("items")).isEmpty();
        // search text is data, never SQL or query syntax
        get(null, "/api/public/learning?q=" + java.net.URLEncoder.encode("'; drop table learning_item; --", "UTF-8"), 200);
        get(null, "/api/public/learning?q=" + java.net.URLEncoder.encode("a & | ! ( <-> :*", "UTF-8"), 200);
    }

    // ------------------------------------------------------------------ search, tags, categories, popular

    @Test
    void searchFindsByWordTagAndSubjectAndPopularRanksByUse() throws Exception {
        String w = "zq" + run;
        Map<String, Object> a = body("TUTORIAL", "Cats and " + w + " basics");
        a.put("tags", List.of("felines", w + "tag"));
        a.put("bodyHtml", "<p>Some text about whiskers</p>");
        Map<String, Object> b = body("BLOG", "Dogs");
        b.put("summary", "A blog that mentions " + w + " only in the summary");
        Map<String, Object> d = body("BLOG", "Birds");
        d.put("bodyHtml", "<p>Deep in the body there is " + w + " once.</p>");
        long ida = post(adminToken, "/api/learning/items", a, 200).get("id").asLong();
        long idb = post(adminToken, "/api/learning/items", b, 200).get("id").asLong();
        long idd = post(adminToken, "/api/learning/items", d, 200).get("id").asLong();
        for (long id : new long[]{ida, idb, idd}) act(adminToken, id, "publish", 200);

        List<String> found = slugs(get(null, "/api/public/learning?q=" + w + "&limit=50", 200));
        assertThat(found).containsExactlyInAnyOrder(slugOf(ida), slugOf(idb), slugOf(idd));
        // newest first, whatever part of the item matched
        assertThat(slugs(get(null, "/api/public/learning?q=" + w, 200))).containsExactly(slugOf(idd), slugOf(idb), slugOf(ida));
        assertThat(slugs(get(null, "/api/public/learning?q=" + w + "&kind=blog", 200))).containsExactlyInAnyOrder(slugOf(idb), slugOf(idd));
        assertThat(slugs(get(null, "/api/public/learning?q=" + w + "&kind=tutorial", 200))).containsExactly(slugOf(ida));
        assertThat(slugs(get(null, "/api/public/learning?q=whisker&limit=50", 200))).contains(slugOf(ida)); // stemming
        assertThat(slugs(get(null, "/api/public/learning?tag=" + w + "tag", 200))).containsExactly(slugOf(ida));
        assertThat(slugs(get(null, "/api/public/learning?tag=" + w + "tag&q=nothing" + w + "here", 200))).isEmpty();

        // subject and its subcategories
        long subject = post(adminToken, "/api/admin/categories", Map.of("title", "Subject " + w), 200).get("id").asLong();
        long sub = post(adminToken, "/api/admin/categories", Map.of("title", "Sub " + w, "parentId", subject), 200).get("id").asLong();
        Map<String, Object> inSub = body("BLOG", "In subcategory " + w);
        inSub.put("categoryId", sub);
        long ids = post(adminToken, "/api/learning/items", inSub, 200).get("id").asLong();
        act(adminToken, ids, "publish", 200);
        assertThat(slugs(get(null, "/api/public/learning?category=" + subject, 200))).containsExactly(slugOf(ids));
        assertThat(slugs(get(null, "/api/public/learning?category=" + sub, 200))).containsExactly(slugOf(ids));
        assertThat(slugs(get(null, "/api/public/learning?category=987654321", 200))).isEmpty();
        JsonNode home = get(null, "/api/public/learning/home", 200);
        boolean counted = false;
        for (JsonNode cat : home.get("categories")) {
            if (cat.get("id").asLong() == subject) { counted = true; assertThat(cat.get("count").asLong()).isEqualTo(1); }
        }
        assertThat(counted).isTrue();

        // popular: views and downloads decide, ties fall back to the newest
        get(null, "/api/public/learning/blog/" + slugOf(idd), 200);
        jdbc.update("update learning_item set view_count = 40 where id = ?", idb);
        assertThat(slugs(get(null, "/api/public/learning?q=" + w + "&sort=popular", 200)).get(0)).isIn(slugOf(idb), slugOf(ida));
        JsonNode popular = get(null, "/api/public/learning?q=" + w + "&sort=popular&limit=1", 200);
        assertThat(slugs(popular)).containsExactly(slugOf(idb));
        JsonNode next = get(null, "/api/public/learning?q=" + w + "&sort=popular&limit=1&cursor=" + popular.get("nextCursor").asText(), 200);
        assertThat(slugs(next)).hasSize(1).doesNotContain(slugOf(idb));
        assertThat(popular.at("/items/0/viewCount").asLong()).isEqualTo(40);
    }

    @Test
    void homeShowsLatestTutorialsAndBlogsAndPopularNotes() throws Exception {
        long tut = create(adminToken, "TUTORIAL", "Home tutorial " + uniq("t"));
        act(adminToken, tut, "publish", 200);
        long blog = create(adminToken, "BLOG", "Home blog " + uniq("t"));
        act(adminToken, blog, "publish", 200);
        long note = create(adminToken, "NOTE", "Home note " + uniq("t"));
        putFile(adminToken, note, pdf(1, "home"), 200);
        act(adminToken, note, "publish", 200);
        JsonNode home = get(null, "/api/public/learning/home", 200);
        assertThat(slugs(wrap(home.get("latestTutorials")))).contains(slugOf(tut));
        assertThat(slugs(wrap(home.get("latestBlogs")))).contains(slugOf(blog));
        assertThat(slugs(wrap(home.get("popularNotes")))).contains(slugOf(note));
        assertThat(home.get("latestTutorials").size()).isLessThanOrEqualTo(8);
        assertThat(raw(null, "/api/public/learning/home").getHeader("Cache-Control")).contains("max-age");
    }

    JsonNode wrap(JsonNode list) {
        var o = json.createObjectNode();
        o.set("items", list);
        return o;
    }

    // ------------------------------------------------------------------ slugs

    @Test
    void slugsAreUniquePerKindFollowTheTitleUntilPublishedAndKeepTheOldLinkAfterwards() throws Exception {
        String t = "Same title " + uniq("t");
        long a = create(adminToken, "BLOG", t);
        long b = create(adminToken, "BLOG", t);
        long tut = create(adminToken, "TUTORIAL", t);
        assertThat(slugOf(a)).isNotEqualTo(slugOf(b));
        assertThat(slugOf(tut)).isEqualTo(slugOf(a)); // another kind: the same link is fine

        // explicit slugs: taken -> 409, malformed -> 400
        Map<String, Object> req = body("BLOG", t);
        req.put("slug", slugOf(a));
        assertThat(code(put(adminToken, "/api/learning/items/" + b, req, 409))).isEqualTo("SLUG_TAKEN");
        req.put("slug", "Bad Slug!");
        put(adminToken, "/api/learning/items/" + b, req, 400);

        // never published: the link follows a new title
        Map<String, Object> retitle = body("BLOG", "A brand new title " + uniq("t"));
        put(adminToken, "/api/learning/items/" + a, retitle, 200);
        assertThat(slugOf(a)).startsWith("a-brand-new-title");

        // once published the link stays when the title changes, and an explicit change leaves a redirect
        act(adminToken, a, "publish", 200);
        String live = slugOf(a);
        Map<String, Object> again = body("BLOG", "Renamed after publishing " + uniq("t"));
        put(adminToken, "/api/learning/items/" + a, again, 200);
        assertThat(slugOf(a)).isEqualTo(live);
        String fresh = "fresh-link-" + run;
        again.put("slug", fresh);
        put(adminToken, "/api/learning/items/" + a, again, 200);
        assertThat(slugOf(a)).isEqualTo(fresh);
        assertThat(get(null, "/api/public/learning/blog/" + fresh, 200).at("/card/slug").asText()).isEqualTo(fresh);
        assertThat(get(null, "/api/public/learning/blog/" + live, 200).get("redirectTo").asText()).isEqualTo(fresh);
        // the old link stays reserved for this item
        Map<String, Object> grab = body("BLOG", "Grabber " + uniq("t"));
        grab.put("slug", live);
        assertThat(code(put(adminToken, "/api/learning/items/" + b, grab, 409))).isEqualTo("SLUG_TAKEN");
        // a link that never was is a plain 404
        get(null, "/api/public/learning/blog/never-existed-" + run, 404);
    }

    // ------------------------------------------------------------------ views

    @Test
    void aReaderCountsOncePerWindowAndTheAuthorNeverCounts() throws Exception {
        Creator c = newCreator();
        long id = publishedBlog(c, "Counting " + uniq("t"));
        String slug = slugOf(id);
        Person reader = registerUser();
        get(c.token(), "/api/public/learning/blog/" + slug, 200); // the author
        get(reader.token(), "/api/public/learning/blog/" + slug, 200);
        get(reader.token(), "/api/public/learning/blog/" + slug, 200);
        get(reader.token(), "/api/public/learning/blog/" + slug, 200);
        assertThat(count("select view_count from learning_item where id = ?", id)).isEqualTo(1);
        get(null, "/api/public/learning/blog/" + slug, 200);
        get(null, "/api/public/learning/blog/" + slug, 200);
        assertThat(count("select view_count from learning_item where id = ?", id)).isEqualTo(2);
        assertThat(get(reader.token(), "/api/public/learning/blog/" + slug, 200).at("/card/viewCount").asLong()).isGreaterThanOrEqualTo(2);
    }

    // ------------------------------------------------------------------ PDF notes

    @Test
    void aNotesPdfIsCheckedStreamedCountedAndReplacedWithoutLosingItsStats() throws Exception {
        Creator c = newCreator();
        long id = create(c.token(), "NOTE", "Algebra notes " + uniq("t"));
        // a note needs its PDF before it goes anywhere
        assertThat(act(c.token(), id, "submit", 400).at("/error/fields/file").isTextual()).isTrue();

        // the file: only a real PDF, by its bytes (not its name or type), non-empty
        putFile(c.token(), id, "<html>not a pdf</html>".getBytes(), 400);
        upload(HttpMethod.PUT, c.token(), "/api/learning/items/" + id + "/file", "evil.pdf", "application/pdf", "MZ\u0090\u0000not a pdf".getBytes(), 400);
        upload(HttpMethod.PUT, c.token(), "/api/learning/items/" + id + "/file", "notes.pdf", "application/pdf", new byte[0], 400);
        putFile(c.token(), id, smallPng(), 400);
        byte[] tooBig = new byte[20 * 1024 * 1024 + 16];
        System.arraycopy("%PDF-1.4\n".getBytes(), 0, tooBig, 0, 9);
        JsonNode big = putFile(c.token(), id, tooBig, 400);
        assertThat(big.at("/error/fields/file").asText()).contains("20 MB");
        // a blog has no file
        long blog = create(c.token(), "BLOG", "Blog " + uniq("t"));
        assertThat(code(putFile(c.token(), blog, pdf(1, "x"), 409))).isEqualTo("NOT_A_NOTE");
        // other workspaces cannot touch it
        putFile(newCreator().token(), id, pdf(1, "x"), 404);
        putFile(registerUser().token(), id, pdf(1, "x"), 403);

        byte[] first = pdf(3, "Algebra");
        JsonNode view = putFile(c.token(), id, first, 200);
        assertThat(view.at("/file/pageCount").asInt()).isEqualTo(3);
        assertThat(view.at("/file/sizeBytes").asLong()).isEqualTo(first.length);
        assertThat(view.at("/file/originalName").asText()).isEqualTo("notes.pdf");
        assertThat(view.at("/file/replacedCount").asInt()).isZero();
        String storedKey = jdbc.queryForObject("select storage_key from learning_note_file where item_id = ?", String.class, id);
        assertThat(storedKey).matches("[0-9a-f-]{36}\\.pdf");
        assertThat(Files.exists(mediaDir.resolve(storedKey))).isTrue();
        // the bytes are not served by the public media endpoint
        get(null, "/api/public/media/" + storedKey, 404);
        // a first page thumbnail is made when the PDF can be rendered, never required
        if (!view.at("/file/thumbnailUrl").isMissingNode() && !view.at("/file/thumbnailUrl").isNull()) {
            assertThat(rawGet(null, view.at("/file/thumbnailUrl").asText(), 200)).isNotEmpty();
        }

        // review, then the public page and the download
        assertThat(act(c.token(), id, "submit", 200).get("status").asText()).isEqualTo("IN_REVIEW");
        post(adminToken, "/api/admin/learning/" + id + "/approve", null, 200);
        String slug = slugOf(id);
        JsonNode detail = get(null, "/api/public/learning/note/" + slug, 200);
        assertThat(detail.get("downloadUrl").asText()).isEqualTo("/api/learning/items/" + id + "/download");
        assertThat(detail.at("/card/pageCount").asInt()).isEqualTo(3);
        assertThat(detail.at("/card/sizeBytes").asLong()).isEqualTo(first.length);

        // the visitor downloads without an account: a PDF attachment with the exact bytes, counted once
        MockHttpServletResponse dl = raw(null, "/api/learning/items/" + id + "/download");
        assertThat(dl.getStatus()).isEqualTo(200);
        assertThat(dl.getContentType()).isEqualTo("application/pdf");
        assertThat(dl.getHeader("Content-Disposition")).startsWith("attachment").contains("notes.pdf");
        assertThat(dl.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(dl.getContentAsByteArray()).isEqualTo(first);
        assertThat(count("select download_count from learning_item where id = ?", id)).isEqualTo(1);
        assertThat(count("select count(*) from learning_download where item_id = ?", id)).isEqualTo(1);
        assertThat(count("select count(*) from learning_download where item_id = ? and user_id is null", id)).isEqualTo(1);
        // a signed-in reader is recorded; the author's own download is a preview and is not counted
        Person reader = registerUser();
        rawGet(reader.token(), "/api/learning/items/" + id + "/download", 200);
        assertThat(count("select count(*) from learning_download where item_id = ? and user_id is not null", id)).isEqualTo(1);
        rawGet(c.token(), "/api/learning/items/" + id + "/download", 200);
        assertThat(count("select download_count from learning_item where id = ?", id)).isEqualTo(2);
        // a continuation (Range) request is not a new download
        var ranged = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/learning/items/" + id + "/download")
                .header("Range", "bytes=0-9")).andReturn().getResponse();
        assertThat(ranged.getStatus()).isIn(200, 206);
        assertThat(count("select download_count from learning_item where id = ?", id)).isEqualTo(2);
        // downloads that do not exist
        rawGet(null, "/api/learning/items/987654321/download", 404);
        long blogPub = publishedBlog(c, "Not a note " + uniq("t"));
        rawGet(null, "/api/learning/items/" + blogPub + "/download", 404);

        // the admin can ask for a login before notes are downloaded
        try {
            put(adminToken, "/api/admin/learning/settings", Map.of("requireReviewForPublic", true, "requireLoginForNoteDownload", true, "learningNoteMaxMb", 20, "collegeMediaQuotaMb", 500), 200);
            assertThat(code(json.readTree(raw(null, "/api/learning/items/" + id + "/download").getContentAsString()))).isEqualTo("LOGIN_REQUIRED");
            assertThat(raw(null, "/api/learning/items/" + id + "/download").getStatus()).isEqualTo(401);
            rawGet(reader.token(), "/api/learning/items/" + id + "/download", 200);
        } finally {
            put(adminToken, "/api/admin/learning/settings", Map.of("requireReviewForPublic", true, "requireLoginForNoteDownload", false, "learningNoteMaxMb", 20, "collegeMediaQuotaMb", 500), 200);
        }
        rawGet(null, "/api/learning/items/" + id + "/download", 200);

        // replacing the PDF of a published public note waits for review: readers still get the old file, the stats stay
        byte[] second = pdf(5, "Algebra second edition");
        JsonNode pending = putFile(c.token(), id, second, 200);
        assertThat(pending.at("/pendingRevision/file/pageCount").asInt()).isEqualTo(5);
        assertThat(pending.at("/file/pageCount").asInt()).isEqualTo(3);
        assertThat(rawGet(null, "/api/learning/items/" + id + "/download", 200)).isEqualTo(first);
        long downloadsBefore = count("select download_count from learning_item where id = ?", id);
        post(adminToken, "/api/admin/learning/" + id + "/approve", null, 200);
        assertThat(rawGet(null, "/api/learning/items/" + id + "/download", 200)).isEqualTo(second);
        assertThat(count("select download_count from learning_item where id = ?", id)).isEqualTo(downloadsBefore + 1);
        JsonNode after = get(c.token(), "/api/learning/items/" + id, 200);
        assertThat(after.at("/file/pageCount").asInt()).isEqualTo(5);
        assertThat(after.at("/file/replacedCount").asInt()).isEqualTo(1);
        assertThat(after.get("downloadCount").asLong()).isEqualTo(downloadsBefore + 1);
        assertThat(Files.exists(mediaDir.resolve(storedKey))).as("the replaced file is removed").isFalse();

        // taking it down closes the download too
        post(adminToken, "/api/admin/learning/" + id + "/take-down", Map.of("reason", "Wrong content"), 200);
        rawGet(null, "/api/learning/items/" + id + "/download", 404);
        rawGet(reader.token(), "/api/learning/items/" + id + "/download", 404);
    }

    @Test
    void collegeNotesAreDownloadedByMembersOnlyAndReplacedAtOnce() throws Exception {
        College c = newCollege();
        long d1 = dept(c, "Maths"), d2 = dept(c, "Physics");
        Member student = member(c, "STUDENT", d1);
        Member outsider = member(c, "STUDENT", d2);
        Member teacher = member(c, "TEACHER", d1);
        long id = collegeItem(teacher.token(), "NOTE", "College note " + uniq("t"), "DEPARTMENT", List.of(d1));
        byte[] first = pdf(2, "College");
        putFile(teacher.token(), id, first, 200);
        act(teacher.token(), id, "publish", 200);

        rawGet(null, "/api/learning/items/" + id + "/download", 404);
        rawGet(outsider.token(), "/api/learning/items/" + id + "/download", 404);
        rawGet(registerUser().token(), "/api/learning/items/" + id + "/download", 404);
        assertThat(rawGet(student.token(), "/api/learning/items/" + id + "/download", 200)).isEqualTo(first);
        assertThat(count("select download_count from learning_item where id = ?", id)).isEqualTo(1);

        // college content needs no review: a new file replaces the old one at once and the stats stay
        byte[] second = pdf(4, "College v2");
        JsonNode view = putFile(teacher.token(), id, second, 200);
        assertThat(view.get("pendingRevision").isNull()).isTrue();
        assertThat(view.at("/file/replacedCount").asInt()).isEqualTo(1);
        assertThat(view.get("downloadCount").asLong()).isEqualTo(1);
        assertThat(rawGet(student.token(), "/api/learning/items/" + id + "/download", 200)).isEqualTo(second);
        // the platform admin can open any note's file for a review without it being counted
        assertThat(rawGet(adminToken, "/api/learning/items/" + id + "/download", 200)).isEqualTo(second);
        assertThat(count("select download_count from learning_item where id = ?", id)).isEqualTo(2);
    }

    // ------------------------------------------------------------------ media for college staff

    @Test
    void collegeStaffUploadImagesWithinTheQuotaAndUseThemOnQuestionsAndCovers() throws Exception {
        College c = newCollege();
        College other = newCollege();
        Member teacher = member(c, "TEACHER");
        Member student = member(c, "STUDENT");

        upload(HttpMethod.POST, student.token(), "/api/org/media", "a.png", "image/png", smallPng(), 403);
        upload(HttpMethod.POST, null, "/api/org/media", "a.png", "image/png", smallPng(), 401);
        upload(HttpMethod.POST, newCreator().token(), "/api/org/media", "a.png", "image/png", smallPng(), 403);
        upload(HttpMethod.POST, teacher.token(), "/api/org/media", "a.png", "image/png", "<svg/>".getBytes(), 400);
        upload(HttpMethod.POST, teacher.token(), "/api/org/media", "a.png", "image/png", new byte[3 * 1024 * 1024], 400);
        JsonNode img = upload(HttpMethod.POST, teacher.token(), "/api/org/media", "pic.png", "image/png", smallPng(), 200);
        String key = img.get("storageKey").asText();
        assertThat(img.get("url").asText()).startsWith("/api/public/media/");
        // the library of a college is shared by its staff and nobody else's
        assertThat(ids(get(c.admin().token(), "/api/org/media", 200), "storageKey")).contains(key);
        assertThat(ids(get(other.admin().token(), "/api/org/media", 200), "storageKey")).doesNotContain(key);
        get(student.token(), "/api/org/media", 403);

        // a question image: from the college's own media, never another college's
        Map<String, Object> q = new HashMap<>(single("Image question " + uniq("q")));
        q.put("imageKey", key);
        assertThat(post(teacher.token(), "/api/org/questions", q, 200).get("imageKey").asText()).isEqualTo(key);
        post(other.admin().token(), "/api/org/questions", q, 400);
        q.put("imageKey", "not-an-uploaded-file.png");
        post(teacher.token(), "/api/org/questions", q, 400);

        // a cover for learning content
        long item = create(teacher.token(), "BLOG", "With cover " + uniq("t"));
        JsonNode covered = upload(HttpMethod.PUT, teacher.token(), "/api/learning/items/" + item + "/cover", "cover.png", "image/png", smallPng(), 200);
        // Phase 13: a college item's cover is served by the visibility-checked cover endpoint, not by the open media address
        assertThat(covered.get("coverUrl").asText()).startsWith("/api/learning/items/" + item + "/cover?v=");
        assertThat(ids(get(c.admin().token(), "/api/org/media", 200), "storageKey")).as("covers stay out of the library").hasSize(1);
        upload(HttpMethod.PUT, teacher.token(), "/api/learning/items/" + item + "/cover", "cover.png", "image/png", "GIF89a".getBytes(), 400);

        // the quota: 1 MB for this test, each image about half of it
        try {
            put(adminToken, "/api/admin/learning/settings", Map.of("requireReviewForPublic", true, "requireLoginForNoteDownload", false, "learningNoteMaxMb", 20, "collegeMediaQuotaMb", 1), 200);
            College small = newCollege();
            byte[] half = noisePng(380);
            assertThat(half.length).isBetween(300_000, 500_000);
            upload(HttpMethod.POST, small.admin().token(), "/api/org/media", "h1.png", "image/png", half, 200);
            upload(HttpMethod.POST, small.admin().token(), "/api/org/media", "h2.png", "image/png", half, 200);
            JsonNode full = upload(HttpMethod.POST, small.admin().token(), "/api/org/media", "h3.png", "image/png", half, 409);
            assertThat(code(full)).isEqualTo("MEDIA_QUOTA_EXCEEDED");
            assertThat(full.at("/error/data/quotaBytes").asLong()).isEqualTo(1024 * 1024);
            // other colleges are not affected, and the platform admin's and creators' libraries stay unlimited
            upload(HttpMethod.POST, other.admin().token(), "/api/org/media", "h1.png", "image/png", half, 200);
        } finally {
            put(adminToken, "/api/admin/learning/settings", Map.of("requireReviewForPublic", true, "requireLoginForNoteDownload", false, "learningNoteMaxMb", 20, "collegeMediaQuotaMb", 500), 200);
        }
    }

    // ------------------------------------------------------------------ author lifecycle

    @Test
    void theAuthorLifecycleFollowsTheStateMachine() throws Exception {
        College c = newCollege();
        Member teacher = member(c, "TEACHER");
        long id = deptItem(teacher, "TUTORIAL", "Lifecycle " + uniq("t"), "<p>Text</p>");
        // a draft can be edited, archived, deleted; it cannot be unpublished
        assertThat(code(act(teacher.token(), id, "unpublish", 409))).isEqualTo("INVALID_STATUS");
        assertThat(code(act(teacher.token(), id, "unarchive", 409))).isEqualTo("INVALID_STATUS");
        assertThat(act(teacher.token(), id, "archive", 200).get("status").asText()).isEqualTo("ARCHIVED");
        assertThat(code(put(teacher.token(), "/api/learning/items/" + id, body("TUTORIAL", "x title"), 409))).isEqualTo("ITEM_NOT_EDITABLE");
        assertThat(act(teacher.token(), id, "unarchive", 200).get("status").asText()).isEqualTo("DRAFT");
        // an empty tutorial cannot be published
        long emptyId = deptItem(teacher, "TUTORIAL", "Empty " + uniq("t"), "<p> </p>");
        assertThat(act(teacher.token(), emptyId, "publish", 400).at("/error/fields/bodyHtml").isTextual()).isTrue();
        // publish, unpublish, publish again (college content: no review)
        assertThat(act(teacher.token(), id, "publish", 200).get("status").asText()).isEqualTo("PUBLISHED");
        assertThat(code(act(teacher.token(), id, "publish", 409))).isEqualTo("INVALID_STATUS");
        assertThat(count("select count(*) from learning_item where id = ? and published_at is not null", id)).isEqualTo(1);
        assertThat(act(teacher.token(), id, "unpublish", 200).get("status").asText()).isEqualTo("UNPUBLISHED");
        assertThat(act(teacher.token(), id, "publish", 200).get("status").asText()).isEqualTo("PUBLISHED");
        // only a draft that was never published can be deleted
        assertThat(code(delete(teacher.token(), "/api/learning/items/" + id, 409))).isEqualTo("ITEM_NOT_DELETABLE");
        delete(teacher.token(), "/api/learning/items/" + emptyId, 204);
        get(teacher.token(), "/api/learning/items/" + emptyId, 404);
        // allowed actions tell the screen what to show
        assertThat(get(teacher.token(), "/api/learning/items/" + id, 200).get("allowedActions").toString()).contains("UNPUBLISH").contains("ARCHIVE").doesNotContain("SUBMIT");
        // the author list filters and pages
        assertThat(idsOf(get(teacher.token(), "/api/learning/items?status=PUBLISHED", 200))).containsExactly(id);
        assertThat(idsOf(get(teacher.token(), "/api/learning/items?kind=BLOG", 200))).isEmpty();
        get(teacher.token(), "/api/learning/items?limit=101", 400);
        get(teacher.token(), "/api/learning/items?status=BOGUS", 400);
    }

    long deptItem(Member m, String kind, String title, String bodyHtml) throws Exception {
        Map<String, Object> b = body(kind, title);
        b.put("bodyHtml", bodyHtml);
        b.put("departmentIds", List.of(m.deptId()));
        return post(m.token(), "/api/learning/items", b, 200).get("id").asLong();
    }

    // ------------------------------------------------------------------ public pages

    @Test
    void searchEnginePagesAndTheSitemapCoverPublicItemsOnly() throws Exception {
        College c = newCollege();
        Creator creator = newCreator();
        long pub = publishedBlog(creator, "Seo public " + uniq("t"));
        long closed = collegeItem(c.admin().token(), "BLOG", "Seo college " + uniq("t"), "COLLEGE", null);
        act(c.admin().token(), closed, "publish", 200);
        long draft = create(creator.token(), "TUTORIAL", "Seo draft " + uniq("t"));

        String sitemap = new String(rawGet(null, "/sitemap.xml", 200), java.nio.charset.StandardCharsets.UTF_8);
        assertThat(sitemap).contains("https://quiz.example/learn/blog/" + slugOf(pub)).contains("https://quiz.example/learn</loc>")
                .doesNotContain(slugOf(closed)).doesNotContain(slugOf(draft));
        // the meta pages: a closed item looks exactly like a missing one
        for (long id : new long[]{closed, draft}) {
            String kind = id == draft ? "tutorial" : "blog";
            assertThat(raw(null, "/learn/" + kind + "/" + slugOf(id)).getStatus()).isEqualTo(404);
        }
        assertThat(raw(null, "/learn").getStatus()).isEqualTo(200);
        assertThat(raw(null, "/learn/blogs").getStatus()).isEqualTo(200);
        assertThat(raw(null, "/learn/videos").getStatus()).isEqualTo(404);

        // an old link redirects permanently
        put(creator.token(), "/api/learning/items/" + pub, withSlug(body("BLOG", "Seo public renamed"), "seo-new-" + run), 200);
        post(adminToken, "/api/admin/learning/" + pub + "/approve", null, 200);
        String oldSlug = jdbc.queryForObject("select old_slug from learning_slug_history where item_id = ?", String.class, pub);
        MockHttpServletResponse moved = raw(null, "/learn/blog/" + oldSlug);
        assertThat(moved.getStatus()).isEqualTo(301);
        assertThat(moved.getHeader("Location")).endsWith("/learn/blog/seo-new-" + run);
    }

    Map<String, Object> withSlug(Map<String, Object> b, String slug) {
        b.put("slug", slug);
        return b;
    }
}
