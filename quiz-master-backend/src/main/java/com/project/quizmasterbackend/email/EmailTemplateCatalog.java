package com.project.quizmasterbackend.email;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The email templates an admin can edit: key, plain-language name, whether the recipient can switch it off, and the placeholders each
 * one may use (the {{names}} of the built-in template, so exactly what the sending code supplies) with a description and a sample value
 * for previews.
 */
@Component
public class EmailTemplateCatalog {

    public record Entry(String key, String label, String description, NotificationCategory category) {
        public boolean critical() {
            return category == null || category.critical();
        }
    }

    public record Placeholder(String name, String description, String sample) {
    }

    private static final Map<String, Entry> ENTRIES = new LinkedHashMap<>();

    private static void add(String key, String label, String description, NotificationCategory category) {
        ENTRIES.put(key, new Entry(key, label, description, category));
    }

    static {
        add("password-reset", "Password reset", "Sent when someone asks to reset a password.", NotificationCategory.PASSWORD_RESET);
        add("password-changed", "Password changed notice", "Security notice after a password was changed.", NotificationCategory.SECURITY_NOTICE);
        add("email-verify", "Email verification", "Asks a new account to confirm its email address.", NotificationCategory.EMAIL_VERIFICATION);
        add("member-invite", "Member invite", "Welcomes a person added to a college.", NotificationCategory.INVITE);
        add("creator-welcome", "Creator welcome", "Sent when a creator profile is created.", NotificationCategory.INVITE);
        add("import-finished", "Member import finished", "Tells a college admin that a bulk import is done.", NotificationCategory.INVITE);
        add("test-email", "Test email", "Sent by the platform admin to test email delivery.", NotificationCategory.SECURITY_NOTICE);
        add("quiz-assigned", "Quiz assigned", "A quiz was assigned to a student.", NotificationCategory.QUIZ_ASSIGNED);
        add("quiz-scheduled", "Exam time set or changed", "The exam window of an assigned quiz was set or changed.", NotificationCategory.QUIZ_SCHEDULED);
        add("exam-reminder", "Exam reminder", "Sent before an exam opens (24 hours and 1 hour by default).", NotificationCategory.EXAM_REMINDER);
        add("exam-cancelled", "Exam cancelled", "An assigned exam was withdrawn.", NotificationCategory.EXAM_CANCELLED);
        add("attempt-submitted", "Submission receipt", "Confirms that an attempt was submitted (not sent when the result is shown at once).", NotificationCategory.ATTEMPT_RECEIPT);
        add("result-published", "Result published", "A result was published; carries the result card PDF.", NotificationCategory.RESULT_PUBLISHED);
        add("certificate-issued", "Certificate issued", "A certificate was issued; carries the certificate PDF.", NotificationCategory.CERTIFICATE_ISSUED);
        add("payment-succeeded", "Payment received", "A quiz purchase was paid; carries the receipt PDF.", NotificationCategory.PAYMENT_NOTICE);
        add("payment-failed", "Payment failed", "A quiz purchase did not go through.", NotificationCategory.PAYMENT_NOTICE);
        add("refund-processed", "Refund processed", "A refund was sent back to the buyer.", NotificationCategory.PAYMENT_NOTICE);
        add("refund-rejected", "Refund request rejected", "A refund request was not approved.", NotificationCategory.PAYMENT_NOTICE);
        add("payout-account-ready", "Payout account ready", "A creator's payout account can receive earnings.", NotificationCategory.PAYMENT_NOTICE);
        add("learning-submitted", "Learning content to review", "Sent to the platform admins when a creator submits a tutorial, blog or note (or an edit of a published one) for review.", NotificationCategory.LEARNING_NOTICE);
        add("learning-approved", "Learning content approved", "Tells an author their tutorial, blog or note is published.", NotificationCategory.LEARNING_NOTICE);
        add("learning-rejected", "Learning content rejected", "Tells an author their submission was not approved, with the reason.", NotificationCategory.LEARNING_NOTICE);
        add("learning-taken-down", "Learning content taken down", "Tells an author the platform admin took their content down, with the reason.", NotificationCategory.LEARNING_NOTICE);
        add("email-change-notice", "Email change requested", "Sent to the old address when someone asks to change the email address of an account.", NotificationCategory.SECURITY_NOTICE);
        add("platform-role-changed", "Platform access changed", "Tells a person that a platform administrator changed their platform roles, with the reason.", NotificationCategory.SECURITY_NOTICE);
        add("export-ready", "Report export ready", "Tells a person that a large report they asked for is ready to download.", NotificationCategory.EXPORT_NOTICE);
        add("contact-received", "Contact message received", "Sent to the platform admins when the contact form is used.", NotificationCategory.SECURITY_NOTICE);
    }

    private static final Map<String, String[]> PLACEHOLDERS = new LinkedHashMap<>();

    private static void p(String name, String description, String sample) {
        PLACEHOLDERS.put(name, new String[]{description, sample});
    }

    static {
        p("recipientName", "The recipient's first name (or username)", "Asha");
        p("collegeName", "The college that sent it", "Sunrise College");
        p("quizTitle", "The quiz title", "Physics Midterm");
        p("windowText", "The exam window, for example 2026-12-20 10:00 to 2026-12-20 12:00 (IST)", "2026-12-20 10:00 to 2026-12-20 12:00 (IST)");
        p("previousWindowText", "The exam window before the change", "2026-12-18 10:00 to 2026-12-18 12:00 (IST)");
        p("quizLink", "Link to the student's exams page", "https://quiz.example/my-exams");
        p("startsAtText", "When the exam opens", "2026-12-20 10:00 (IST)");
        p("startsInText", "How long until it opens, for example 24 hours", "24 hours");
        p("reasonText", "Why the exam was cancelled", "The quiz was withdrawn by your college.");
        p("submittedAtText", "When the attempt was submitted", "2026-12-19 09:41 (IST)");
        p("resultsNote", "What happens to the result next", "Your result will be published by your examiner.");
        p("resultsLink", "Link to the student's results or exams page", "https://quiz.example/my-exams");
        p("verificationCode", "The code printed on a certificate", "QC-AB12-CD34");
        p("ownerName", "The college, creator or Quiz Master that issued it", "Sunrise College");
        p("certificatesLink", "Link to the student's certificates page", "https://quiz.example/certificates");
        p("resetLink", "The one-time link to choose a new password", "https://quiz.example/reset-password?token=SAMPLE");
        p("verifyLink", "The one-time link to confirm the email address", "https://quiz.example/verify-email?token=SAMPLE");
        p("expiresInText", "How long the link works", "60 minutes");
        p("changedOn", "The date the password changed (YYYY-MM-DD)", "2026-12-19");
        p("loginLink", "Link to the sign-in page", "https://quiz.example/login");
        p("deviceLabel", "The name of the new device, for example Chrome on Windows", "Chrome on Windows");
        p("registeredOn", "The date the device was registered (YYYY-MM-DD)", "2026-12-20");
        p("devicesLink", "Link to the person's devices page", "https://quiz.example/my-devices");
        p("senderName", "Name typed in the contact form", "Ravi Kumar");
        p("senderEmail", "Email typed in the contact form", "ravi@example.com");
        p("contactSubject", "Subject typed in the contact form", "Question about plans");
        p("contactMessage", "Message typed in the contact form", "Hello, I would like to know more.");
        p("adminLink", "Link to the contact messages screen", "https://quiz.example/admin/contact-messages");
        p("roleLabel", "The role the person was given", "a student");
        p("username", "The person's username", "asha.k");
        p("publicLink", "The creator's public page", "https://quiz.example/creator/asha");
        p("createdCount", "New accounts created by an import", "40");
        p("addedCount", "Existing users added by an import", "5");
        p("skippedCount", "Rows skipped by an import", "2");
        p("reviewLink", "Link to review an import", "https://quiz.example/org/imports/1");
        p("requestedBy", "Who asked for the test email", "a platform admin");
        p("sentOn", "Date the email was sent (YYYY-MM-DD)", "2026-12-19");
        p("provider", "The email provider in use", "DEV");
        p("paymentRef", "The payment reference printed on the receipt", "QP-7K3D-9XPA");
        p("amountText", "The amount paid, for example INR 499.00", "INR 499.00");
        p("paidOn", "The date the payment was received (YYYY-MM-DD)", "2026-12-19");
        p("demoNote", "A short note on demo payments (empty for real ones)", "This was a demo payment: no money was charged.");
        p("purchasesLink", "Link to the buyer's purchases page", "https://quiz.example/my-purchases");
        p("refundAmountText", "The amount refunded, for example INR 499.00", "INR 499.00");
        p("noteText", "The note the admin wrote when rejecting a refund", "The quiz was already attempted.");
        p("itemTitle", "The title of the tutorial, blog or note", "Algebra basics");
        p("itemKindLabel", "What it is: Tutorial, Blog or PDF note", "Tutorial");
        p("authorName", "Who wrote it", "Asha Rao");
        p("reviewKindNote", "Says whether it is a new submission or an edit of a published item", "It is a new submission.");
        p("queueLink", "Link to the review queue", "https://quiz.example/admin/learning/review");
        p("itemLink", "Public link of the content", "https://quiz.example/learn/tutorial/algebra-basics");
        p("studioLink", "Link to the author's learning studio", "https://quiz.example/studio/learning");
        p("newEmailMasked", "The requested new address with most of it hidden", "r***@example.com");
        p("requestedOn", "The date the change was requested (YYYY-MM-DD)", "2026-12-19");
        p("rolesText", "The platform roles the person has now", "Platform administrator, member");
        p("reportTitle", "The name of the report", "Results by quiz");
        p("formatText", "The file type: CSV, Excel or PDF", "Excel");
        p("rowCountText", "How many rows the report has, for example 12,400 rows", "12,400 rows");
        p("expiresOn", "The last day the file can be downloaded (YYYY-MM-DD)", "2026-12-26");
        p("exportsLink", "Link to the person's exports page", "https://quiz.example/exports");
        p("earningsLink", "Link to the creator's earnings page", "https://quiz.example/creator/earnings");
    }

    /** Phase 16.4: listed (and editable) only while the API security layer is on, so nothing new shows while it is off. */
    private static final Entry DEVICE_NEW = new Entry("device-new", "New device registered",
            "Security notice when a new browser or device is registered for secure requests.", NotificationCategory.SECURITY_NOTICE);

    private final EmailTemplates templates;
    private final boolean securityLayerOn;

    public EmailTemplateCatalog(EmailTemplates templates, @org.springframework.beans.factory.annotation.Value("${security.api.enabled:false}") boolean securityLayerOn) {
        this.templates = templates;
        this.securityLayerOn = securityLayerOn;
    }

    public List<Entry> entries() {
        List<Entry> all = new ArrayList<>(ENTRIES.values());
        if (securityLayerOn) all.add(DEVICE_NEW);
        return all;
    }

    public Entry entry(String key) {
        if (key == null) return null;
        return securityLayerOn && DEVICE_NEW.key().equals(key) ? DEVICE_NEW : ENTRIES.get(key);
    }

    /** The placeholders the template may use: every {{name}} of its built-in subject, HTML and text, which is all the sending code supplies. */
    public Set<String> allowed(String key) {
        EmailTemplates.Parts b = templates.builtIn(key);
        Set<String> names = new LinkedHashSet<>();
        names.addAll(EmailTemplates.placeholdersIn(b.subject()));
        names.addAll(EmailTemplates.placeholdersIn(b.html()));
        names.addAll(EmailTemplates.placeholdersIn(b.text()));
        return names;
    }

    public List<Placeholder> placeholders(String key) {
        List<Placeholder> out = new ArrayList<>();
        for (String name : allowed(key)) {
            String[] d = PLACEHOLDERS.get(name);
            out.add(new Placeholder(name, d == null ? name : d[0], d == null ? "Sample " + name : d[1]));
        }
        return out;
    }

    /** Sample values for a preview: one per allowed placeholder. */
    public Map<String, String> samples(String key) {
        Map<String, String> m = new LinkedHashMap<>();
        for (Placeholder p : placeholders(key)) m.put(p.name(), p.sample());
        return m;
    }
}
