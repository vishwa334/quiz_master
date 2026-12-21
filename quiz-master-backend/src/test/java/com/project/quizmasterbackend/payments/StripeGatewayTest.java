package com.project.quizmasterbackend.payments;

import org.junit.jupiter.api.Test;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The real Stripe adapter's signature check, offline: the header is computed here exactly as Stripe does (HMAC-SHA256 of "timestamp.body"). */
class StripeGatewayTest {

    static final String SECRET = "whsec_test_secret_for_unit_tests";
    final StripeGateway gateway = new StripeGateway("sk_test_unit", SECRET, "IN");

    static final String BODY = "{\"id\":\"evt_1\",\"type\":\"checkout.session.completed\",\"data\":{\"object\":{\"id\":\"cs_1\",\"payment_status\":\"paid\",\"amount_total\":4900}}}";

    static String sign(String body, long timestamp, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hex = HexFormat.of().formatHex(mac.doFinal((timestamp + "." + body).getBytes(StandardCharsets.UTF_8)));
        return "t=" + timestamp + ",v1=" + hex;
    }

    static long now() {
        return Instant.now().getEpochSecond();
    }

    @Test
    void aCorrectlySignedBodyIsAcceptedAndParsed() throws Exception {
        PaymentGateway.GatewayEvent e = gateway.verifyWebhook(BODY.getBytes(StandardCharsets.UTF_8), sign(BODY, now(), SECRET));
        assertThat(e.id()).isEqualTo("evt_1");
        assertThat(e.type()).isEqualTo("checkout.session.completed");
        assertThat(e.object().path("id").asText()).isEqualTo("cs_1");
        assertThat(e.object().path("amount_total").asLong()).isEqualTo(4900);
    }

    @Test
    void aWrongSecretATamperedBodyAndAMissingHeaderAreRefused() throws Exception {
        byte[] body = BODY.getBytes(StandardCharsets.UTF_8);
        assertThatThrownBy(() -> gateway.verifyWebhook(body, sign(BODY, now(), "whsec_someone_else")))
                .isInstanceOf(PaymentGateway.InvalidSignatureException.class);
        assertThatThrownBy(() -> gateway.verifyWebhook(BODY.replace("4900", "1").getBytes(StandardCharsets.UTF_8), sign(BODY, now(), SECRET)))
                .isInstanceOf(PaymentGateway.InvalidSignatureException.class);
        assertThatThrownBy(() -> gateway.verifyWebhook(body, null)).isInstanceOf(PaymentGateway.InvalidSignatureException.class);
        assertThatThrownBy(() -> gateway.verifyWebhook(body, "")).isInstanceOf(PaymentGateway.InvalidSignatureException.class);
        assertThatThrownBy(() -> gateway.verifyWebhook(body, "garbage")).isInstanceOf(PaymentGateway.InvalidSignatureException.class);
    }

    @Test
    void aReplayedOldSignatureIsRefused() throws Exception {
        long old = now() - 3_600;
        assertThatThrownBy(() -> gateway.verifyWebhook(BODY.getBytes(StandardCharsets.UTF_8), sign(BODY, old, SECRET)))
                .isInstanceOf(PaymentGateway.InvalidSignatureException.class);
    }

    @Test
    void aSignedBodyThatIsNotAStripeEventIsRefused() throws Exception {
        String notEvent = "{\"hello\":\"world\"}";
        assertThatThrownBy(() -> gateway.verifyWebhook(notEvent.getBytes(StandardCharsets.UTF_8), sign(notEvent, now(), SECRET)))
                .isInstanceOf(PaymentGateway.InvalidSignatureException.class);
        String notJson = "not json at all";
        assertThatThrownBy(() -> gateway.verifyWebhook(notJson.getBytes(StandardCharsets.UTF_8), sign(notJson, now(), SECRET)))
                .isInstanceOf(PaymentGateway.InvalidSignatureException.class);
    }

    @Test
    void keysNeverAppearInStoredErrorTexts() {
        assertThat(StripeGateway.scrub("Invalid API Key provided: sk_live_abc123XYZ and whsec_zzz9 and rk_test_q1")).doesNotContain("abc123XYZ").doesNotContain("zzz9")
                .doesNotContain("q1").contains("[redacted]");
    }

    @Test
    void theDemoGatewayHasNoWebhookAndMovesNoMoney() {
        DemoGateway demo = new DemoGateway();
        assertThat(demo.type()).isEqualTo(GatewayType.DEMO);
        assertThatThrownBy(() -> demo.verifyWebhook(new byte[0], "x")).isInstanceOf(PaymentGateway.InvalidSignatureException.class);
        PaymentGateway.CheckoutSession s = demo.createCheckout(new PaymentGateway.CheckoutRequest("QP-AAAA-BBBB", "k", "t", 100, "INR", null, null, 0, "s", "c"));
        assertThat(s.url()).isNull();
        assertThat(demo.accountStatus("acct_demo_1").chargesEnabled()).isTrue();
    }
}
