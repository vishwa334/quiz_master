package com.project.quizmasterbackend.learning;

import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AccountEmails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

/**
 * The learning emails (Phase 10 queue and templates): learning-submitted (to every active platform admin), learning-approved,
 * learning-rejected and learning-taken-down (to the author). All are critical: they ignore notification settings. Each is queued
 * after the change that caused it has committed (a rollback leaves no email, a mail problem never fails the change) and once per event (dedupe keys).
 */
@Component
public class LearningEmails {

    private final EmailService emails;
    private final MailAfterCommit mail;
    private final UserRepository users;
    private final String baseUrl;

    public LearningEmails(EmailService emails, MailAfterCommit mail, UserRepository users, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.emails = emails;
        this.mail = mail;
        this.users = users;
        this.baseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    /** To every active platform admin: a new submission (revisionId null) or an edit of a published item. */
    @Transactional
    public void submitted(LearningItem item, String authorName, Long revisionId) {
        String note = revisionId == null ? "It is a new submission." : "It is an edit of an item that is already published; the live version stays visible until you decide.";
        String event = revisionId == null ? "item-" + item.getSubmittedAt().toEpochMilli() : "rev-" + revisionId;
        java.util.List<Runnable> jobs = new java.util.ArrayList<>();
        for (User admin : users.findActiveAdmins()) {
            if (!AccountEmails.reachable(admin)) continue;
            jobs.add(() -> emails.queue(new EmailRequest("learning-submitted", Map.of("recipientName", AccountEmails.nameOf(admin), "authorName", authorName,
                    "itemTitle", item.getTitle(), "itemKindLabel", item.getKind().label(), "reviewKindNote", note,
                    "queueLink", baseUrl + "/admin/learning/review"),
                    admin.getEmail(), AccountEmails.nameOf(admin), null, null, "learning-submitted:" + item.getId() + ":" + event + ":" + admin.getUserId())));
        }
        mail.queue("learning-submitted", jobs);
    }

    @Transactional
    public void approved(LearningItem item, String eventKey) {
        User u = author(item);
        if (u == null) return;
        mail.queue("learning-approved", () -> emails.queue(new EmailRequest("learning-approved", Map.of("recipientName", AccountEmails.nameOf(u), "itemTitle", item.getTitle(),
                "itemKindLabel", item.getKind().label(), "itemLink", itemLink(item), "studioLink", baseUrl + "/studio/learning"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "learning-approved:" + item.getId() + ":" + eventKey)));
    }

    @Transactional
    public void rejected(LearningItem item, String reason, String eventKey) {
        User u = author(item);
        if (u == null) return;
        mail.queue("learning-rejected", () -> emails.queue(new EmailRequest("learning-rejected", Map.of("recipientName", AccountEmails.nameOf(u), "itemTitle", item.getTitle(),
                "itemKindLabel", item.getKind().label(), "reasonText", reason, "studioLink", baseUrl + "/studio/learning"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "learning-rejected:" + item.getId() + ":" + eventKey)));
    }

    @Transactional
    public void takenDown(LearningItem item, String reason, String eventKey) {
        User u = author(item);
        if (u == null) return;
        mail.queue("learning-taken-down", () -> emails.queue(new EmailRequest("learning-taken-down", Map.of("recipientName", AccountEmails.nameOf(u), "itemTitle", item.getTitle(),
                "itemKindLabel", item.getKind().label(), "reasonText", reason, "studioLink", baseUrl + "/studio/learning"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "learning-taken-down:" + item.getId() + ":" + eventKey)));
    }

    private User author(LearningItem item) {
        User u = users.findById(item.getAuthorUserId()).orElse(null);
        return AccountEmails.reachable(u) ? u : null;
    }

    /** The public link of the item, or the studio when it is not public (college content). */
    String itemLink(LearningItem item) {
        return item.getVisibility() == LearningVisibility.PUBLIC ? baseUrl + "/learn/" + item.getKind().word() + "/" + item.getSlug() : baseUrl + "/learning";
    }
}
