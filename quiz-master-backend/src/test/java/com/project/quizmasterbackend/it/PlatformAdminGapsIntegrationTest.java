package com.project.quizmasterbackend.it;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 13, the platform admin's part and the small gaps of phases 10 and 12, on the real schema: platform role changes with their safeguards,
 * the one platform settings screen (a facade over the existing stores), the read-only directories, change of the person's own email address,
 * and the learning covers (removal, the private cover endpoint, the home switch).
 */
class PlatformAdminGapsIntegrationTest extends LearningTestBase {

    static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");

    /** Mails queued by this class would wait in the shared schema in front of the mails other classes wait for: remove them when the class is done. */
    java.sql.Timestamp mailsFrom;

    @org.junit.jupiter.api.BeforeAll
    void markMailStart() {
        mailsFrom = jdbc.queryForObject("select now()", java.sql.Timestamp.class);
    }

    @org.junit.jupiter.api.AfterAll
    void removeQueuedMails() {
        jdbc.update("delete from email_outbox where status = 'QUEUED' and created_at >= ?", mailsFrom);
    }

    long myAdminId() throws Exception {
        return get(adminToken, "/api/me", 200).at("/user/userId").asLong();
    }

    // ------------------------------------------------------------------ platform roles

    @Test
    void platformRolesChangeOnlyWithAReasonAndTheSafeguardsHold() throws Exception {
        Person target = registerUser();
        String url = "/api/admin/users/" + target.id() + "/platform-roles";
        String mail = emailOf(target);

        // who may, and what must be given
        put(target.token(), url, Map.of("roles", List.of("ADMIN"), "reason", "Let me in"), 403);
        put(null, url, Map.of("roles", List.of("ADMIN"), "reason", "x"), 401);
        assertThat(code(put(adminToken, url, Map.of("roles", List.of("ADMIN")), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(put(adminToken, url, Map.of("roles", List.of("ADMIN"), "reason", "   "), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(put(adminToken, url, Map.of("roles", List.of("ADMIN"), "reason", "x".repeat(501)), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(put(adminToken, url, Map.of("roles", List.of("SUPERUSER"), "reason", "Typo"), 400))).isEqualTo("VALIDATION_FAILED");
        put(adminToken, "/api/admin/users/999999999/platform-roles", Map.of("roles", List.of("ADMIN"), "reason", "Nobody"), 404);
        assertThat(code(put(adminToken, url, Map.of("roles", List.of("USER"), "reason", "Same as now"), 409))).isEqualTo("NO_CHANGE");
        get(target.token(), "/api/admin/audit-log", 403);

        // promote: USER stays, ADMIN is added, the person is told, the change is audited with the reason
        JsonNode promoted = put(adminToken, url, Map.of("roles", List.of("ADMIN"), "reason", "Joins the platform team"), 200);
        assertThat(promoted.get("roles").toString()).isEqualTo("[\"ADMIN\",\"USER\"]");
        assertThat(count("select count(*) from user_role where user_id = ? and role_id = 'ADMIN'", target.id())).isEqualTo(1);
        assertThat(mails("platform-role-changed", mail)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select body_text from email_outbox where template = 'platform-role-changed' and to_address = ? order by id desc limit 1", String.class, mail))
                .contains("platform administrator").contains("Joins the platform team");
        assertThat(count("select count(*) from audit_log where action = 'PLATFORM_ROLES_CHANGED' and target_id = ? and details like '%Joins the platform team%'", target.id())).isEqualTo(1);
        // the new power is live at once (roles are read from the database on every request)
        get(target.token(), "/api/admin/audit-log", 200);
        assertThat(code(put(adminToken, url, Map.of("roles", List.of("ADMIN", "USER"), "reason", "Again"), 409))).isEqualTo("NO_CHANGE");

        // demote: the person loses ADMIN at once, USER stays
        JsonNode demoted = put(adminToken, url, Map.of("roles", List.of("USER"), "reason", "Left the team"), 200);
        assertThat(demoted.get("roles").toString()).isEqualTo("[\"USER\"]");
        get(target.token(), "/api/admin/audit-log", 403);
        assertThat(mails("platform-role-changed", mail)).isEqualTo(2);

        // an empty list still keeps USER
        put(adminToken, url, Map.of("roles", List.of("ADMIN"), "reason", "Back"), 200);
        assertThat(put(adminToken, url, Map.of("roles", List.of(), "reason", "Clean up"), 200).get("roles").toString()).isEqualTo("[\"USER\"]");
    }

    @Test
    void anAdminCannotRemoveTheirOwnAdminRoleNorTheLastOne() throws Exception {
        long me = myAdminId();
        JsonNode refused = put(adminToken, "/api/admin/users/" + me + "/platform-roles", Map.of("roles", List.of("USER"), "reason", "Stepping down"), 409);
        assertThat(code(refused)).isEqualTo("CANNOT_REMOVE_OWN_ADMIN");
        assertThat(count("select count(*) from user_role where user_id = ? and role_id = 'ADMIN'", me)).isEqualTo(1);
        // keeping ADMIN is never a removal: the test admin was made without USER, so the first request only adds it, the second changes nothing
        put(adminToken, "/api/admin/users/" + me + "/platform-roles", Map.of("roles", List.of("ADMIN"), "reason", "Add the member role"), 200);
        assertThat(code(put(adminToken, "/api/admin/users/" + me + "/platform-roles", Map.of("roles", List.of("ADMIN"), "reason", "Same"), 409))).isEqualTo("NO_CHANGE");
    }

    // ------------------------------------------------------------------ platform settings

    @Test
    void platformSettingsAreOneScreenOverTheExistingStores() throws Exception {
        get(null, "/api/admin/platform-settings", 401);
        get(registerUser().token(), "/api/admin/platform-settings", 403);
        JsonNode before = get(adminToken, "/api/admin/platform-settings", 200);
        for (String field : List.of("senderName", "senderAddress", "commissionDefaultPercent", "requireVerifiedEmailToAttempt", "examReminderOffsets", "contactFormEnabled",
                "requireReviewForPublic", "requireLoginForNoteDownload", "learningNoteMaxMb", "collegeMediaQuotaMb", "homeLearningRowsVisible")) {
            assertThat(before.has(field)).as(field).isTrue();
        }
        assertThat(before.get("homeLearningRowsVisible").asBoolean()).isTrue();
        int auditBefore = count("select count(*) from audit_log where action = 'PLATFORM_SETTINGS_UPDATED'");
        try {
            JsonNode updated = put(adminToken, "/api/admin/platform-settings", Map.of("commissionDefaultPercent", new BigDecimal("12.5"), "senderName", "Quiz Master Team",
                    "contactFormEnabled", false, "learningNoteMaxMb", 7, "homeLearningRowsVisible", false), 200);
            assertThat(updated.get("commissionDefaultPercent").asDouble()).isEqualTo(12.5);
            assertThat(updated.get("senderName").asText()).isEqualTo("Quiz Master Team");
            assertThat(updated.get("contactFormEnabled").asBoolean()).isFalse();
            assertThat(updated.get("learningNoteMaxMb").asInt()).isEqualTo(7);
            assertThat(updated.get("homeLearningRowsVisible").asBoolean()).isFalse();
            // what was left out stays as it was
            assertThat(updated.get("requireReviewForPublic").asBoolean()).isEqualTo(before.get("requireReviewForPublic").asBoolean());
            assertThat(updated.get("collegeMediaQuotaMb").asInt()).isEqualTo(before.get("collegeMediaQuotaMb").asInt());
            assertThat(updated.get("examReminderOffsets")).isEqualTo(before.get("examReminderOffsets"));
            assertThat(get(adminToken, "/api/admin/platform-settings", 200)).isEqualTo(updated);
            assertThat(count("select count(*) from audit_log where action = 'PLATFORM_SETTINGS_UPDATED'")).isEqualTo(auditBefore + 1);

            // the existing stores really changed (no second copy): the commission service, the learning settings, the public home
            assertThat(jdbc.queryForObject("select setting_value from platform_setting where setting_key = 'learningNoteMaxMb'", String.class)).isEqualTo("7");
            JsonNode home = get(null, "/api/public/learning/home", 200);
            assertThat(home.get("rowsVisible").asBoolean()).isFalse();
            assertThat(home.get("latestBlogs")).isEmpty();
            assertThat(home.get("categories")).isEmpty();

            // wrong values are refused and change nothing
            assertThat(code(put(adminToken, "/api/admin/platform-settings", Map.of("commissionDefaultPercent", new BigDecimal("101")), 400))).isEqualTo("VALIDATION_FAILED");
            assertThat(code(put(adminToken, "/api/admin/platform-settings", Map.of("senderAddress", "not-an-address"), 400))).isEqualTo("VALIDATION_FAILED");
            assertThat(code(put(adminToken, "/api/admin/platform-settings", Map.of("examReminderOffsets", List.of("soon")), 400))).isEqualTo("VALIDATION_FAILED");
            assertThat(get(adminToken, "/api/admin/platform-settings", 200)).isEqualTo(updated);
        } finally {
            // put every setting back (the schema is shared)
            Map<String, Object> restore = new java.util.HashMap<>();
            restore.put("commissionDefaultPercent", before.get("commissionDefaultPercent").decimalValue());
            restore.put("senderName", before.get("senderName").asText(""));
            restore.put("senderAddress", before.get("senderAddress").asText(""));
            restore.put("contactFormEnabled", before.get("contactFormEnabled").asBoolean());
            restore.put("learningNoteMaxMb", before.get("learningNoteMaxMb").asInt());
            restore.put("homeLearningRowsVisible", before.get("homeLearningRowsVisible").asBoolean());
            put(adminToken, "/api/admin/platform-settings", restore, 200);
        }
        assertThat(get(null, "/api/public/learning/home", 200).get("rowsVisible").asBoolean()).isTrue();
    }

    // ------------------------------------------------------------------ read-only directories

    @Test
    void theAdminDirectoriesListEveryCollegeAndNobodyElseMaySee() throws Exception {
        College a = newCollege();
        College b = newCollege();
        long dA = dept(a, "North");
        long dB = dept(b, "South");
        Member tA = member(a, "TEACHER", dA);
        Member sA = member(a, "STUDENT", dA);
        Member sB = member(b, "STUDENT", dB);

        JsonNode depts = get(adminToken, "/api/admin/departments?organisationId=" + a.id(), 200);
        assertThat(depts.get("items")).hasSize(1);
        JsonNode d = depts.get("items").get(0);
        assertThat(d.get("id").asLong()).isEqualTo(dA);
        assertThat(d.get("organisationId").asLong()).isEqualTo(a.id());
        assertThat(d.get("organisationName").asText()).isNotBlank();
        assertThat(d.get("teachers").asLong()).isEqualTo(1);
        assertThat(d.get("students").asLong()).isEqualTo(1);
        assertThat(get(adminToken, "/api/admin/departments?q=" + d.get("name").asText().substring(0, 5), 200).get("items").size()).isGreaterThanOrEqualTo(1);

        JsonNode students = get(adminToken, "/api/admin/students?organisationId=" + a.id(), 200);
        assertThat(ids(students, "username")).containsExactly(sA.username());
        JsonNode row = students.get("items").get(0);
        assertThat(row.get("organisationId").asLong()).isEqualTo(a.id());
        assertThat(row.get("departments").get(0).get("id").asLong()).isEqualTo(dA);
        assertThat(row.get("role").asText()).isEqualTo("STUDENT");
        assertThat(ids(get(adminToken, "/api/admin/teachers?organisationId=" + a.id(), 200), "username")).containsExactly(tA.username());
        assertThat(ids(get(adminToken, "/api/admin/students?organisationId=" + b.id(), 200), "username")).containsExactly(sB.username());
        assertThat(ids(get(adminToken, "/api/admin/students?departmentId=" + dB, 200), "username")).containsExactly(sB.username());
        assertThat(ids(get(adminToken, "/api/admin/students?organisationId=" + a.id() + "&q=" + sA.username(), 200), "username")).containsExactly(sA.username());
        assertThat(get(adminToken, "/api/admin/students?organisationId=" + a.id() + "&status=SUSPENDED", 200).get("items")).isEmpty();

        // cursor paging
        member(a, "STUDENT", dA);
        member(a, "STUDENT", dA);
        JsonNode first = get(adminToken, "/api/admin/students?organisationId=" + a.id() + "&limit=2", 200);
        assertThat(first.get("items")).hasSize(2);
        JsonNode second = get(adminToken, "/api/admin/students?organisationId=" + a.id() + "&limit=2&cursor=" + first.get("nextCursor").asText(), 200);
        assertThat(second.get("items")).hasSize(1);
        assertThat(second.get("nextCursor").isNull()).isTrue();

        for (String path : List.of("departments", "teachers", "students")) {
            get(a.admin().token(), "/api/admin/" + path, 403);
            get(sA.token(), "/api/admin/" + path, 403);
            get(null, "/api/admin/" + path, 401);
        }
    }

    // ------------------------------------------------------------------ change of the person's own email address

    String tokenIn(String template, String to) {
        String body = jdbc.queryForObject("select body_text from email_outbox where template = ? and to_address = ? order by id desc limit 1", String.class, template, to);
        Matcher m = TOKEN.matcher(body);
        assertThat(m.find()).as("token link in %s", body).isTrue();
        return m.group(1);
    }

    @Test
    void anEmailAddressChangesOnlyAfterTheLinkSentToTheNewAddressIsUsed() throws Exception {
        Person p = registerUser();
        String oldMail = emailOf(p);
        String newMail = uniq("fresh") + "@example.test";

        post(null, "/api/me/email", Map.of("newEmail", newMail, "currentPassword", PW), 401);
        assertThat(code(post(p.token(), "/api/me/email", Map.of("newEmail", newMail, "currentPassword", "wrong-password"), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(p.token(), "/api/me/email", Map.of("newEmail", "not-an-address", "currentPassword", PW), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(p.token(), "/api/me/email", Map.of("newEmail", oldMail.toUpperCase(), "currentPassword", PW), 400))).isEqualTo("VALIDATION_FAILED");
        assertThat(code(post(p.token(), "/api/me/email", Map.of("newEmail", emailOf(registerUser()), "currentPassword", PW), 400))).as("uniqueness").isEqualTo("VALIDATION_FAILED");
        assertThat(mails("email-verify", newMail)).isZero();

        JsonNode accepted = post(p.token(), "/api/me/email", Map.of("newEmail", newMail, "currentPassword", PW), 202);
        assertThat(accepted.get("status").asText()).isEqualTo("PENDING");
        assertThat(accepted.get("pendingEmail").asText()).isEqualTo(newMail);
        // nothing changed yet: the old address still works and is shown, the new one is pending
        JsonNode me = get(p.token(), "/api/me", 200);
        assertThat(me.at("/user/email").asText()).isEqualTo(oldMail);
        assertThat(me.get("pendingEmail").asText()).isEqualTo(newMail);
        assertThat(mails("email-verify", newMail)).as("the link goes to the new address").isEqualTo(1);
        assertThat(mails("email-change-notice", oldMail)).as("the old address is warned").isEqualTo(1);
        String notice = jdbc.queryForObject("select body_text from email_outbox where template = 'email-change-notice' and to_address = ? order by id desc limit 1", String.class, oldMail);
        assertThat(notice).doesNotContain(newMail).contains("***");
        assertThat(count("select count(*) from audit_log where action = 'EMAIL_CHANGE_REQUESTED' and target_id = ?", p.id())).isEqualTo(1);

        String token = tokenIn("email-verify", newMail);
        assertThat(count("select count(*) from auth_token where token_hash = ? and purpose = 'EMAIL_CHANGE'", com.project.quizmasterbackend.services.AuthTokenService.hash(token))).isEqualTo(1);
        post(null, "/api/auth/verify-email", Map.of("token", token), 200);
        JsonNode after = get(p.token(), "/api/me", 200);
        assertThat(after.at("/user/email").asText()).isEqualTo(newMail);
        assertThat(after.get("pendingEmail").isNull()).isTrue();
        assertThat(after.get("emailVerified").asBoolean()).isTrue();
        assertThat(count("select count(*) from audit_log where action = 'EMAIL_CHANGED' and target_id = ?", p.id())).isEqualTo(1);
        assertThat(code(post(null, "/api/auth/verify-email", Map.of("token", token), 400))).as("a link works once").isEqualTo("TOKEN_INVALID");
        // the new address is now taken
        assertThat(code(post(registerUser().token(), "/api/me/email", Map.of("newEmail", newMail, "currentPassword", PW), 400))).isEqualTo("VALIDATION_FAILED");
    }

    @Test
    void aNewRequestReplacesTheOldLinkAndAnAddressTakenInTheMeantimeIsRefused() throws Exception {
        Person p = registerUser();
        String first = uniq("one") + "@example.test";
        String second = uniq("two") + "@example.test";
        post(p.token(), "/api/me/email", Map.of("newEmail", first, "currentPassword", PW), 202);
        String firstToken = tokenIn("email-verify", first);
        post(p.token(), "/api/me/email", Map.of("newEmail", second, "currentPassword", PW), 202);
        assertThat(get(p.token(), "/api/me", 200).get("pendingEmail").asText()).isEqualTo(second);
        assertThat(code(post(null, "/api/auth/verify-email", Map.of("token", firstToken), 400))).as("the older link is dead").isEqualTo("TOKEN_INVALID");

        // somebody registers the address before the link is used
        String secondToken = tokenIn("email-verify", second);
        post(null, "/api/register", Map.of("firstName", "Quick", "lastName", "One", "username", uniq("quick"), "password", PW, "email", second), 200);
        assertThat(code(post(null, "/api/auth/verify-email", Map.of("token", secondToken), 409))).isEqualTo("EMAIL_TAKEN");
        JsonNode me = get(p.token(), "/api/me", 200);
        assertThat(me.at("/user/email").asText()).isEqualTo(emailOf(p));
    }

    @Test
    void emailChangeRequestsAreRateLimitedPerPerson() throws Exception {
        Person p = registerUser();
        for (int i = 0; i < 5; i++) post(p.token(), "/api/me/email", Map.of("newEmail", uniq("rl") + "@example.test", "currentPassword", PW), 202);
        assertThat(code(post(p.token(), "/api/me/email", Map.of("newEmail", uniq("rl") + "@example.test", "currentPassword", PW), 429))).isEqualTo("RATE_LIMITED");
        // another person is not affected
        post(registerUser().token(), "/api/me/email", Map.of("newEmail", uniq("rl") + "@example.test", "currentPassword", PW), 202);
    }

    // ------------------------------------------------------------------ learning covers

    @Test
    void aCollegeCoverIsServedOnlyToPeopleWhoMayReadTheItem() throws Exception {
        College c = newCollege();
        College other = newCollege();
        Member teacher = member(c, "TEACHER");
        Member student = member(c, "STUDENT");
        Member outsider = member(other, "STUDENT");
        Person plain = registerUser();

        Map<String, Object> b = body("BLOG", "College cover " + uniq("cc"));
        b.put("visibility", "COLLEGE");
        long id = post(c.admin().token(), "/api/learning/items", b, 200).get("id").asLong();
        JsonNode view = upload(HttpMethod.PUT, c.admin().token(), "/api/learning/items/" + id + "/cover", "cover.png", "image/png", smallPng(), 200);
        assertThat(view.get("coverUrl").asText()).startsWith("/api/learning/items/" + id + "/cover?v=");
        String key = jdbc.queryForObject("select m.storage_key from media_asset m join learning_item i on i.cover_media_id = m.id where i.id = ?", String.class, id);

        // not published yet: only the author and the college admin can see the cover
        assertThat(rawGet(c.admin().token(), "/api/learning/items/" + id + "/cover", 200).length).isGreaterThan(20);
        rawGet(student.token(), "/api/learning/items/" + id + "/cover", 404);
        rawGet(null, "/api/learning/items/" + id + "/cover", 404);
        act(c.admin().token(), id, "publish", 200);

        var res = raw(student.token(), "/api/learning/items/" + id + "/cover");
        assertThat(res.getStatus()).isEqualTo(200);
        assertThat(res.getContentType()).isEqualTo("image/png");
        assertThat(res.getHeader("Cache-Control")).contains("private");
        assertThat(res.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(raw(teacher.token(), "/api/learning/items/" + id + "/cover").getStatus()).isEqualTo(200);
        assertThat(raw(adminToken, "/api/learning/items/" + id + "/cover").getStatus()).isEqualTo(200);
        // people outside the college, the signed-out and a plain user get a 404, exactly like a cover that does not exist
        rawGet(outsider.token(), "/api/learning/items/" + id + "/cover", 404);
        rawGet(plain.token(), "/api/learning/items/" + id + "/cover", 404);
        rawGet(null, "/api/learning/items/" + id + "/cover", 404);
        rawGet(student.token(), "/api/learning/items/999999999/cover", 404);
        // and the open media address no longer serves it
        assertThat(raw(null, "/api/public/media/" + key).getStatus()).isEqualTo(404);
        assertThat(raw(student.token(), "/api/public/media/" + key).getStatus()).isEqualTo(404);
    }

    @Test
    void aPublicCoverKeepsItsOpenAddressAndAllowsAnonymousReading() throws Exception {
        Creator c = newCreator();
        long id = publishedBlog(c, "Public cover " + uniq("pc"));
        JsonNode edit = upload(HttpMethod.PUT, c.token(), "/api/learning/items/" + id + "/cover", "cover.png", "image/png", smallPng(), 200);
        assertThat(edit.at("/pendingRevision/coverUrl").asText()).startsWith("/api/public/media/");
        post(adminToken, "/api/admin/learning/" + id + "/approve", null, 200);
        String url = get(null, "/api/public/learning/blog/" + slugOf(id), 200).at("/card/coverUrl").asText();
        assertThat(url).startsWith("/api/public/media/");
        assertThat(raw(null, url).getStatus()).isEqualTo(200);
        assertThat(raw(null, "/api/learning/items/" + id + "/cover").getStatus()).isEqualTo(200);
    }

    @Test
    void aCoverCanBeRemovedDirectlyOrThroughReviewForPublishedPublicContent() throws Exception {
        College c = newCollege();
        Member teacher = member(c, "TEACHER");
        Member student = member(c, "STUDENT");

        // a college draft: removed at once, the file goes with it
        Map<String, Object> b = body("BLOG", "Remove me " + uniq("rm"));
        b.put("visibility", "DEPARTMENT");
        b.put("departmentIds", List.of(teacher.deptId()));
        long id = post(teacher.token(), "/api/learning/items", b, 200).get("id").asLong();
        assertThat(code(delete(teacher.token(), "/api/learning/items/" + id + "/cover", 409))).isEqualTo("NO_COVER");
        upload(HttpMethod.PUT, teacher.token(), "/api/learning/items/" + id + "/cover", "cover.png", "image/png", smallPng(), 200);
        long mediaId = jdbc.queryForObject("select cover_media_id from learning_item where id = ?", Long.class, id);
        delete(student.token(), "/api/learning/items/" + id + "/cover", 403);
        JsonNode removed = delete(teacher.token(), "/api/learning/items/" + id + "/cover", 200);
        assertThat(removed.get("coverUrl").isNull()).isTrue();
        assertThat(count("select count(*) from media_asset where id = ?", mediaId)).isZero();
        assertThat(jdbc.queryForObject("select cover_media_id from learning_item where id = ?", Long.class, id)).isNull();
        assertThat(count("select count(*) from audit_log where action = 'LEARNING_COVER_REMOVED' and target_id = ?", id)).isEqualTo(1);
        assertThat(code(delete(teacher.token(), "/api/learning/items/" + id + "/cover", 409))).isEqualTo("NO_COVER");
        delete(null, "/api/learning/items/" + id + "/cover", 401);

        // a published public creator item: the removal waits for the admin like any edit, the live cover stays until then
        Creator creator = newCreator();
        long pub = publishedBlog(creator, "Public removal " + uniq("pr"));
        upload(HttpMethod.PUT, creator.token(), "/api/learning/items/" + pub + "/cover", "cover.png", "image/png", smallPng(), 200);
        post(adminToken, "/api/admin/learning/" + pub + "/approve", null, 200);
        String slug = slugOf(pub);
        assertThat(get(null, "/api/public/learning/blog/" + slug, 200).at("/card/coverUrl").isNull()).isFalse();

        int reviewMails = mails("learning-submitted", adminEmail());
        JsonNode pending = delete(creator.token(), "/api/learning/items/" + pub + "/cover", 200);
        assertThat(pending.at("/pendingRevision/removeCover").asBoolean()).isTrue();
        assertThat(pending.get("coverUrl").isNull()).as("the live item still shows its cover").isFalse();
        assertThat(get(null, "/api/public/learning/blog/" + slug, 200).at("/card/coverUrl").isNull()).isFalse();
        assertThat(mails("learning-submitted", adminEmail()) - reviewMails).as("the admin is asked to review").isEqualTo(1);
        // asking again changes nothing and sends nothing more
        delete(creator.token(), "/api/learning/items/" + pub + "/cover", 200);
        assertThat(mails("learning-submitted", adminEmail()) - reviewMails).isEqualTo(1);
        assertThat(count("select count(*) from learning_item_revision where item_id = ? and status = 'PENDING'", pub)).isEqualTo(1);

        post(adminToken, "/api/admin/learning/" + pub + "/approve", null, 200);
        assertThat(get(null, "/api/public/learning/blog/" + slug, 200).at("/card/coverUrl").isNull()).isTrue();
        assertThat(jdbc.queryForObject("select cover_media_id from learning_item where id = ?", Long.class, pub)).isNull();

        // a rejected removal keeps the cover
        upload(HttpMethod.PUT, creator.token(), "/api/learning/items/" + pub + "/cover", "cover.png", "image/png", smallPng(), 200);
        post(adminToken, "/api/admin/learning/" + pub + "/approve", null, 200);
        delete(creator.token(), "/api/learning/items/" + pub + "/cover", 200);
        post(adminToken, "/api/admin/learning/" + pub + "/reject", Map.of("reason", "Keep the picture"), 200);
        assertThat(get(null, "/api/public/learning/blog/" + slug, 200).at("/card/coverUrl").isNull()).isFalse();
        assertThat(get(creator.token(), "/api/learning/items/" + pub, 200).get("pendingRevision").isNull()).isTrue();
    }

    List<String> list(JsonNode n) {
        List<String> out = new ArrayList<>();
        n.forEach(x -> out.add(x.asText()));
        return out;
    }
}
