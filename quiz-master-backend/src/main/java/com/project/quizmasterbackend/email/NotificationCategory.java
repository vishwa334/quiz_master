package com.project.quizmasterbackend.email;

import java.util.List;
import java.util.Arrays;

/**
 * What kind of email it is, for the recipient's notification settings. Only the non-critical categories can be switched off
 * (decision of 2026-12-19); the critical ones are always sent.
 */
public enum NotificationCategory {
    QUIZ_ASSIGNED("Quiz assigned", "A quiz is assigned to you", false),
    QUIZ_SCHEDULED("Exam time set or changed", "The exam window of one of your quizzes is set or changed", false),
    EXAM_REMINDER("Exam reminders", "A reminder before an exam opens", false),
    EXAM_CANCELLED("Exam cancelled", "An exam assigned to you is withdrawn", false),
    ATTEMPT_RECEIPT("Submission receipt", "A receipt when you submit an attempt", false),

    PASSWORD_RESET("Password reset", "Needed to recover your account", true),
    EMAIL_VERIFICATION("Email verification", "Needed to confirm your address", true),
    INVITE("Invitations and welcome", "Needed to join a college or workspace", true),
    RESULT_PUBLISHED("Result published", "Your result, with the result card PDF", true),
    CERTIFICATE_ISSUED("Certificate issued", "Your certificate, with the PDF", true),
    SECURITY_NOTICE("Security notices", "Alerts about your account", true),
    PAYMENT_NOTICE("Payments and refunds", "Receipts, failed payments, refunds and payout account updates", true),
    LEARNING_NOTICE("Learning content", "Review decisions and take-downs of tutorials, blogs and notes you publish", true),
    EXPORT_NOTICE("Report exports", "Tells you when a large report you asked for is ready to download", true);

    private final String label;
    private final String description;
    private final boolean critical;

    NotificationCategory(String label, String description, boolean critical) {
        this.label = label;
        this.description = description;
        this.critical = critical;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    /** Critical emails are always sent, whatever the recipient's settings. */
    public boolean critical() {
        return critical;
    }

    /** The categories a person can switch off. */
    public static List<NotificationCategory> editable() {
        return Arrays.stream(values()).filter(c -> !c.critical).toList();
    }
}
