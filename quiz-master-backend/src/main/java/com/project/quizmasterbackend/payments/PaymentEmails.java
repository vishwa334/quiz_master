package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.email.EmailAttachmentRef;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AccountEmails;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

/**
 * The payment emails (Phase 10 queue and templates): payment-succeeded (with the receipt PDF, built when the email is sent),
 * payment-failed, refund-processed, refund-rejected and payout-account-ready. All are critical: they ignore notification settings.
 * Each is queued inside the transaction of the change that caused it (a rollback leaves no email) and once per event (dedupe keys).
 */
@Component
public class PaymentEmails {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyy-MM-dd").withZone(ZoneId.of("Asia/Kolkata"));

    private final EmailService emails;
    private final MailAfterCommit mail;
    private final UserRepository users;
    private final String baseUrl;

    public PaymentEmails(EmailService emails, MailAfterCommit mail, UserRepository users, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.emails = emails;
        this.mail = mail;
        this.users = users;
        this.baseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    @Transactional
    public void succeeded(Payment p, String quizTitle) {
        User u = buyer(p);
        if (u == null) return;
        String demo = p.getGateway() == GatewayType.DEMO ? "This was a demo payment: no money was charged." : "";
        mail.queue("payment-succeeded", () -> emails.queue(new EmailRequest("payment-succeeded", Map.of("recipientName", AccountEmails.nameOf(u), "quizTitle", quizTitle,
                "paymentRef", p.getPublicRef(), "amountText", Money.text(p.getAmountPaise(), p.getCurrency()),
                "paidOn", DAY.format(p.getPaidAt()), "demoNote", demo, "purchasesLink", baseUrl + "/my-purchases"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "payment-succeeded:" + p.getId())
                .withAttachments(java.util.List.of(EmailAttachmentRef.paymentReceipt(p.getId(), "receipt-" + p.getPublicRef() + ".pdf")))));
    }

    @Transactional
    public void failed(Payment p, String quizTitle, String reason) {
        User u = buyer(p);
        if (u == null) return;
        mail.queue("payment-failed", () -> emails.queue(new EmailRequest("payment-failed", Map.of("recipientName", AccountEmails.nameOf(u), "quizTitle", quizTitle,
                "paymentRef", p.getPublicRef(), "amountText", Money.text(p.getAmountPaise(), p.getCurrency()),
                "reasonText", reason == null || reason.isBlank() ? "The payment did not go through." : reason,
                "purchasesLink", baseUrl + "/my-purchases"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "payment-failed:" + p.getId())));
    }

    @Transactional
    public void refundProcessed(Payment p, Refund r, String quizTitle) {
        User u = buyer(p);
        if (u == null) return;
        mail.queue("refund-processed", () -> emails.queue(new EmailRequest("refund-processed", Map.of("recipientName", AccountEmails.nameOf(u), "quizTitle", quizTitle,
                "paymentRef", p.getPublicRef(), "refundAmountText", Money.text(r.getAmountPaise(), p.getCurrency()),
                "purchasesLink", baseUrl + "/my-purchases"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "refund-processed:" + r.getId())));
    }

    @Transactional
    public void refundRejected(Payment p, Refund r, String quizTitle) {
        User u = buyer(p);
        if (u == null) return;
        String note = r.getDecisionNote() == null || r.getDecisionNote().isBlank() ? "No reason was given." : r.getDecisionNote();
        mail.queue("refund-rejected", () -> emails.queue(new EmailRequest("refund-rejected", Map.of("recipientName", AccountEmails.nameOf(u), "quizTitle", quizTitle,
                "paymentRef", p.getPublicRef(), "noteText", note, "purchasesLink", baseUrl + "/my-purchases"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "refund-rejected:" + r.getId())));
    }

    @Transactional
    public void payoutReady(long sellerUserId, boolean demo) {
        User u = users.findById(sellerUserId).orElse(null);
        if (!AccountEmails.reachable(u)) return;
        mail.queue("payout-account-ready", () -> emails.queue(new EmailRequest("payout-account-ready", Map.of("recipientName", AccountEmails.nameOf(u),
                "demoNote", demo ? "This is a demo payout account: no real money moves." : "", "earningsLink", baseUrl + "/creator/earnings"),
                u.getEmail(), AccountEmails.nameOf(u), null, u.getUserId(), "payout-ready:" + sellerUserId + ":" + System.currentTimeMillis())));
    }

    private User buyer(Payment p) {
        User u = users.findById(p.getUserId()).orElse(null);
        return AccountEmails.reachable(u) ? u : null;
    }
}
