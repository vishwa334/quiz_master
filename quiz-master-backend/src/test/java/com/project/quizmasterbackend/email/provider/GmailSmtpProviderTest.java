package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import jakarta.mail.AuthenticationFailedException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.eclipse.angus.mail.smtp.SMTPAddressFailedException;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GmailSmtpProviderTest {

    private final JavaMailSender sender = mock(JavaMailSender.class);
    private final GmailSmtpProvider provider = new GmailSmtpProvider(sender);
    private final OutgoingEmail email = new OutgoingEmail(7, "no-reply@quizmaster.local", "Quiz Master",
            "pat@example.test", "Pat", "Hello", "plain body", "<p>html body</p>");

    private void givenMessage() {
        when(sender.createMimeMessage()).thenAnswer(i -> new MimeMessage(Session.getInstance(new Properties())));
    }

    @Test
    void successSendsMultipartAlternative() throws Exception {
        givenMessage();
        doNothing().when(sender).send(any(MimeMessage.class));
        SendResult r = provider.send(email);
        assertThat(r.ok()).isTrue();
        var captor = org.mockito.ArgumentCaptor.forClass(MimeMessage.class);
        verify(sender).send(captor.capture());
        MimeMessage sent = captor.getValue();
        assertThat(sent.getSubject()).isEqualTo("Hello");
        assertThat(((InternetAddress) sent.getAllRecipients()[0]).getAddress()).isEqualTo("pat@example.test");
        assertThat(sent.getContent()).isInstanceOf(jakarta.mail.Multipart.class);
    }

    @Test
    void authenticationFailureIsPermanent() {
        givenMessage();
        doThrow(new MailAuthenticationException("535 bad credentials", new AuthenticationFailedException("535"))).when(sender).send(any(MimeMessage.class));
        SendResult r = provider.send(email);
        assertThat(r.ok()).isFalse();
        assertThat(r.retryable()).isFalse();
        assertThat(r.error()).doesNotContain("535 bad credentials");
    }

    @Test
    void connectionAndTimeoutProblemsAreRetryable() {
        givenMessage();
        doThrow(new MailSendException("Mail server connection failed", new jakarta.mail.MessagingException("Could not connect", new ConnectException("refused"))))
                .doThrow(new MailSendException("timeout", new jakarta.mail.MessagingException("read", new SocketTimeoutException("Read timed out"))))
                .when(sender).send(any(MimeMessage.class));
        assertThat(provider.send(email).retryable()).isTrue();
        assertThat(provider.send(email).retryable()).isTrue();
    }

    @Test
    void rejectedRecipientIsPermanentButTemporaryRejectionIsRetryable() {
        givenMessage();
        InternetAddress to;
        try {
            to = new InternetAddress("pat@example.test");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        var permanent = new MailSendException(Map.<Object, Exception>of("m", new jakarta.mail.SendFailedException("invalid", new SMTPAddressFailedException(to, "RCPT TO", 550, "no such user"))));
        var temporary = new MailSendException(Map.<Object, Exception>of("m", new jakarta.mail.SendFailedException("try later", new SMTPAddressFailedException(to, "RCPT TO", 450, "mailbox busy"))));
        doThrow(permanent).doThrow(temporary).when(sender).send(any(MimeMessage.class));
        assertThat(provider.send(email).retryable()).isFalse();
        assertThat(provider.send(email).retryable()).isTrue();
    }
}
