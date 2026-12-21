package com.project.quizmasterbackend.email.provider;

import com.project.quizmasterbackend.email.OutgoingEmail;
import com.project.quizmasterbackend.email.SendResult;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.awscore.exception.AwsErrorDetails;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.sesv2.SesV2Client;
import software.amazon.awssdk.services.sesv2.model.MailFromDomainNotVerifiedException;
import software.amazon.awssdk.services.sesv2.model.MessageRejectedException;
import software.amazon.awssdk.services.sesv2.model.SendEmailRequest;
import software.amazon.awssdk.services.sesv2.model.SendEmailResponse;
import software.amazon.awssdk.services.sesv2.model.SesV2Exception;
import software.amazon.awssdk.services.sesv2.model.TooManyRequestsException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SesProviderTest {

    private final SesV2Client client = mock(SesV2Client.class);
    private final SesProvider provider = new SesProvider(client);
    private final OutgoingEmail email = new OutgoingEmail(7, "no-reply@quizmaster.local", "Quiz Master",
            "pat@example.test", "Pat", "Hello", "plain body", "<p>html body</p>");

    private static SesV2Exception error(Class<?> type, int status, String code) {
        AwsErrorDetails details = AwsErrorDetails.builder().errorCode(code).errorMessage("m").build();
        SesV2Exception.Builder b = type == MessageRejectedException.class ? MessageRejectedException.builder()
                : type == MailFromDomainNotVerifiedException.class ? MailFromDomainNotVerifiedException.builder()
                : type == TooManyRequestsException.class ? TooManyRequestsException.builder()
                : SesV2Exception.builder();
        return (SesV2Exception) b.statusCode(status).awsErrorDetails(details).message("m").build();
    }

    @Test
    void successReturnsMessageIdAndBuildsBothBodies() {
        when(client.sendEmail(any(SendEmailRequest.class))).thenReturn(SendEmailResponse.builder().messageId("ses-1").build());
        SendResult r = provider.send(email);
        assertThat(r.ok()).isTrue();
        assertThat(r.messageId()).isEqualTo("ses-1");
        ArgumentCaptor<SendEmailRequest> captor = ArgumentCaptor.forClass(SendEmailRequest.class);
        verify(client).sendEmail(captor.capture());
        SendEmailRequest sent = captor.getValue();
        assertThat(sent.fromEmailAddress()).contains("no-reply@quizmaster.local");
        assertThat(sent.destination().toAddresses().get(0)).contains("pat@example.test");
        assertThat(sent.content().simple().body().text().data()).isEqualTo("plain body");
        assertThat(sent.content().simple().body().html().data()).isEqualTo("<p>html body</p>");
    }

    @Test
    void throttlingAndServerErrorsAreRetryable() {
        when(client.sendEmail(any(SendEmailRequest.class)))
                .thenThrow(error(TooManyRequestsException.class, 429, "TooManyRequestsException"))
                .thenThrow(error(SesV2Exception.class, 503, "ServiceUnavailable"))
                .thenThrow(SdkClientException.create("Unable to execute HTTP request"));
        for (int i = 0; i < 3; i++) {
            SendResult r = provider.send(email);
            assertThat(r.ok()).isFalse();
            assertThat(r.retryable()).as("call %d", i).isTrue();
        }
    }

    @Test
    void rejectedMessageAndUnverifiedDomainArePermanent() {
        when(client.sendEmail(any(SendEmailRequest.class)))
                .thenThrow(error(MessageRejectedException.class, 400, "MessageRejected"))
                .thenThrow(error(MailFromDomainNotVerifiedException.class, 400, "MailFromDomainNotVerifiedException"))
                .thenThrow(error(SesV2Exception.class, 403, "AccessDenied"));
        for (int i = 0; i < 3; i++) {
            SendResult r = provider.send(email);
            assertThat(r.ok()).isFalse();
            assertThat(r.retryable()).as("call %d", i).isFalse();
        }
    }
}
