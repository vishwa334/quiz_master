package com.project.quizmasterbackend.payments;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GatewayChoiceTest {

    @Test
    void stripeWhenBothKeysAreSet() {
        GatewayChoice.Decision d = GatewayChoice.decide("sk_test_x", "whsec_x", "production");
        assertThat(d.type()).isEqualTo(GatewayType.STRIPE);
        assertThat(d.warning()).isNull();
    }

    @Test
    void demoWithAWarningWhenNotConfiguredAndNotInProduction() {
        GatewayChoice.Decision d = GatewayChoice.decide("", "", "development");
        assertThat(d.type()).isEqualTo(GatewayType.DEMO);
        assertThat(d.warning()).contains("DEMO").contains("no real money");
        assertThat(GatewayChoice.decide(null, null, null).type()).isEqualTo(GatewayType.DEMO);
        // one key alone is not enough, and the warning says which is missing
        GatewayChoice.Decision half = GatewayChoice.decide("sk_test_x", " ", "staging");
        assertThat(half.type()).isEqualTo(GatewayType.DEMO);
        assertThat(half.warning()).contains("Only STRIPE_SECRET_KEY");
    }

    @Test
    void demoIsRefusedInProduction() {
        assertThatThrownBy(() -> GatewayChoice.decide("", "", "production")).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("APP_ENV=production").hasMessageContaining("STRIPE_SECRET_KEY");
        assertThatThrownBy(() -> GatewayChoice.decide("sk_test_x", "", "PROD")).isInstanceOf(IllegalStateException.class);
        assertThat(GatewayChoice.isProduction(" Production ")).isTrue();
        assertThat(GatewayChoice.isProduction("prod")).isTrue();
        assertThat(GatewayChoice.isProduction("staging")).isFalse();
        assertThat(GatewayChoice.isProduction(null)).isFalse();
    }

    @Test
    void theApplicationDoesNotStartInProductionWithoutStripeKeys() {
        ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(PaymentGatewayConfig.class);
        runner.withPropertyValues("app.env=production").run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(rootMessage(ctx.getStartupFailure())).contains("DEMO").contains("STRIPE_SECRET_KEY");
        });
        runner.withPropertyValues("app.env=development").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(PaymentGateway.class).type()).isEqualTo(GatewayType.DEMO);
        });
        runner.withPropertyValues("app.env=production", "app.payments.stripe.secret-key=sk_test_x", "app.payments.stripe.webhook-secret=whsec_x").run(ctx -> {
            assertThat(ctx).hasNotFailed();
            assertThat(ctx.getBean(PaymentGateway.class).type()).isEqualTo(GatewayType.STRIPE);
        });
    }

    private static String rootMessage(Throwable t) {
        StringBuilder b = new StringBuilder();
        for (Throwable c = t; c != null; c = c.getCause()) b.append(c.getMessage()).append(' ');
        return b.toString();
    }
}
