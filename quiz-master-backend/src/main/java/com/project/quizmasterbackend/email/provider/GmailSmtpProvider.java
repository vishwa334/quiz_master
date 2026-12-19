package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.MailProperties;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.eclipse.angus.mail.smtp.SMTPSendFailedException;
import org.springframework.mail.MailParseException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.MailPreparationException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;

/** GMAIL: SMTP with an app password (smtp.gmail.com:587, STARTTLS), 10 s connect / 30 s read and write timeouts. */
public class GmailSmtpProvider implements EmailProvider {

    private final JavaMailSender sender;

    public GmailSmtpProvider(JavaMailSender sender) {
        this.sender = sender;
    }

    public static GmailSmtpProvider create(MailProperties.Gmail settings) {
        JavaMailSenderImpl impl = new JavaMailSenderImpl();
        impl.setHost(settings.getHost());
        impl.setPort(settings.getPort());
        impl.setUsername(settings.getUsername());
        impl.setPassword(settings.getAppPassword());
        impl.setDefaultEncoding("UTF-8");
        Properties p = impl.getJavaMailProperties();
        p.put("mail.smtp.auth", "true");
        p.put("mail.smtp.starttls.enable", "true");
        p.put("mail.smtp.starttls.required", "true");
        p.put("mail.smtp.connectiontimeout", "10000");
        p.put("mail.smtp.timeout", "30000");
        p.put("mail.smtp.writetimeout", "30000");
        return new GmailSmtpProvider(impl);
    }

    @Override
    public MailProviderType type() {
        return MailProviderType.GMAIL;
    }

    @Override
    public SendResult send(OutgoingEmail email) {
        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(new InternetAddress(email.fromAddress(), email.fromName(), "UTF-8"));
            helper.setTo(new InternetAddress(email.toAddress(), email.toName() == null ? "" : email.toName(), "UTF-8"));
            helper.setSubject(email.subject());
            helper.setText(email.bodyText(), email.bodyHtml());
            for (OutgoingEmail.Attachment a : email.attachments()) {
                helper.addAttachment(a.filename(), new org.springframework.core.io.ByteArrayResource(a.content()), a.contentType());
            }
            sender.send(message);
            String id = message.getMessageID();
            return SendResult.success(id == null ? "" : id);
        } catch (MailException e) {
            return classify(e);
        } catch (MessagingException | java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            // The message could not even be built (bad address or header): retrying will not help.
            return SendResult.permanent("Email could not be built (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** Auth failure and rejected recipients are permanent; connection problems and timeouts are retryable. */
    static SendResult classify(MailException e) {
        if (e instanceof MailAuthenticationException) {
            return SendResult.permanent("Gmail rejected the username or app password");
        }
        if (e instanceof MailParseException || e instanceof MailPreparationException) {
            return SendResult.permanent("Email could not be prepared (" + e.getClass().getSimpleName() + ")");
        }
        // Spring's JavaMailSenderImpl hides the real MessagingException inside MailSendException.getMessageExceptions().
        List<Throwable> roots = new ArrayList<>();
        roots.add(e);
        if (e instanceof MailSendException m) roots.addAll(Arrays.asList(m.getMessageExceptions()));
        for (Throwable root : roots) {
            for (Throwable t = root; t != null; t = t.getCause() == t ? null : t.getCause()) {
                if (t instanceof AuthenticationFailedException) {
                    return SendResult.permanent("Gmail rejected the username or app password");
                }
                if (t instanceof SMTPAddressFailedException a) {
                    return a.getReturnCode() >= 500
                            ? SendResult.permanent("Recipient rejected by the mail server (SMTP " + a.getReturnCode() + ")")
                            : SendResult.retryable("Recipient temporarily rejected (SMTP " + a.getReturnCode() + ")");
                }
                if (t instanceof SMTPSendFailedException f && f.getReturnCode() >= 500) {
                    return SendResult.permanent("Mail server refused the email (SMTP " + f.getReturnCode() + ")");
                }
            }
        }
        return SendResult.retryable("Mail server not reachable or timed out (" + e.getClass().getSimpleName() + ")");
    }
}
