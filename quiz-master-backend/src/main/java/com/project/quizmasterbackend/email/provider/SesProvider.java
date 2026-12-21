package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.EmailProvider;
import com.project.quizmasterbackend.email.MailProperties;
import com.project.quizmasterbackend.email.MailProviderType;
import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import org.springframework.util.StringUtils;
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials;
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.http.apache.ApacheHttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.Body;
import software.amazon.awssdk.services.sesv2.model.Content;
import software.amazon.awssdk.services.sesv2.model.Destination;
import software.amazon.awssdk.services.sesv2.model.EmailContent;
import software.amazon.awssdk.services.sesv2.model.Message;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;

import java.time.Duration;
import java.util.Set;

/** SES: AWS SDK v2 SesV2Client.sendEmail. Credentials from AWS_ACCESS_KEY_ID/AWS_SECRET_ACCESS_KEY, else the default chain. */
public class SesProvider implements EmailProvider {

    /** SES error codes that mean "this email will never be accepted as it is". */
    private static final Set<String> PERMANENT_CODES = Set.of("MessageRejected", "MailFromDomainNotVerifiedException",
            "MailFromDomainNotVerified", "AccountSuspendedException", "SendingPausedException", "BadRequestException",
            "NotFoundException");

    private final SesV2Client client;

    public SesProvider(SesV2Client client) {
        this.client = client;
    }

    public static SesProvider create(MailProperties.Ses settings) {
        var builder = SesV2Client.builder()
                .region(Region.of(settings.getRegion().trim()))
                .httpClientBuilder(ApacheHttpClient.builder()
                        .connectionTimeout(Duration.ofSeconds(10))
                        .socketTimeout(Duration.ofSeconds(30)))
                .overrideConfiguration(c -> c.apiCallAttemptTimeout(Duration.ofSeconds(35)).apiCallTimeout(Duration.ofSeconds(45)));
        if (StringUtils.hasText(settings.getAccessKeyId()) && StringUtils.hasText(settings.getSecretAccessKey())) {
            builder.credentialsProvider(StaticCredentialsProvider.create(
                    AwsBasicCredentials.create(settings.getAccessKeyId().trim(), settings.getSecretAccessKey().trim())));
        }
        return new SesProvider(builder.build());
    }

    @Override
    public MailProviderType type() {
        return MailProviderType.SES;
    }

    @Override
    public SendResult send(OutgoingEmail email) {
        try {
            if (!email.attachments().isEmpty()) return sendRaw(email);
            SendEmailRequest request = SendEmailRequest.builder()
                    .fromEmailAddress(MailAddresses.format(email.fromAddress(), email.fromName()))
                    .destination(Destination.builder().toAddresses(MailAddresses.format(email.toAddress(), email.toName())).build())
                    .content(EmailContent.builder().simple(Message.builder()
                            .subject(utf8(email.subject()))
                            .body(Body.builder().text(utf8(email.bodyText())).html(utf8(email.bodyHtml())).build())
                            .build()).build())
                    .build();
            SendEmailResponse response = client.sendEmail(request);
            return SendResult.success(response.messageId());
        } catch (SesV2Exception e) {
            return classify(e);
        } catch (SdkClientException e) {
            return SendResult.retryable("Could not reach SES (" + e.getClass().getSimpleName() + ")");
        } catch (SdkException e) {
            return SendResult.retryable("SES client error (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** SES "simple" messages cannot carry attachments, so an email with PDFs is sent as a raw MIME message (built here, in memory). */
    private SendResult sendRaw(OutgoingEmail email) {
        try {
            jakarta.mail.internet.MimeMessage message = new jakarta.mail.internet.MimeMessage(jakarta.mail.Session.getInstance(new java.util.Properties()));
            org.springframework.mail.javamail.MimeMessageHelper helper = new org.springframework.mail.javamail.MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(new jakarta.mail.internet.InternetAddress(email.fromAddress(), email.fromName() == null ? "" : email.fromName(), "UTF-8"));
            helper.setTo(new jakarta.mail.internet.InternetAddress(email.toAddress(), email.toName() == null ? "" : email.toName(), "UTF-8"));
            helper.setSubject(email.subject());
            helper.setText(email.bodyText(), email.bodyHtml());
            for (OutgoingEmail.Attachment a : email.attachments()) {
                helper.addAttachment(a.filename(), new org.springframework.core.io.ByteArrayResource(a.content()), a.contentType());
            }
            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(64 * 1024);
            message.writeTo(out);
            SendEmailRequest request = SendEmailRequest.builder()
                    .fromEmailAddress(MailAddresses.format(email.fromAddress(), email.fromName()))
                    .destination(Destination.builder().toAddresses(MailAddresses.format(email.toAddress(), email.toName())).build())
                    .content(EmailContent.builder().raw(software.amazon.awssdk.services.sesv2.model.RawMessage.builder()
                            .data(software.amazon.awssdk.core.SdkBytes.fromByteArray(out.toByteArray())).build()).build())
                    .build();
            return SendResult.success(client.sendEmail(request).messageId());
        } catch (SesV2Exception e) {
            return classify(e);
        } catch (SdkClientException e) {
            return SendResult.retryable("Could not reach SES (" + e.getClass().getSimpleName() + ")");
        } catch (SdkException e) {
            return SendResult.retryable("SES client error (" + e.getClass().getSimpleName() + ")");
        } catch (jakarta.mail.MessagingException | java.io.IOException | IllegalArgumentException e) {
            return SendResult.permanent("Email could not be built (" + e.getClass().getSimpleName() + ")");
        }
    }

    /** Throttling, quota and 5xx are retryable; rejected message, unverified domain and other 4xx are permanent. */
    static SendResult classify(SesV2Exception e) {
        String code = e.awsErrorDetails() == null ? null : e.awsErrorDetails().errorCode();
        int status = e.statusCode();
        if (e.isThrottlingException() || status == 429 || status >= 500 || status == 408
                || "TooManyRequestsException".equals(code) || "LimitExceededException".equals(code)) {
            return SendResult.retryable("SES temporarily unavailable or throttled (" + (code == null ? "HTTP " + status : code) + ")");
        }
        if (code != null && PERMANENT_CODES.contains(code)) {
            return SendResult.permanent("SES rejected the email (" + code + ")");
        }
        return SendResult.permanent("SES rejected the request (" + (code == null ? "HTTP " + status : code) + ")");
    }

    private static Content utf8(String s) {
        return Content.builder().data(s).charset("UTF-8").build();
    }
}
