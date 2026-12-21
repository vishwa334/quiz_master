package com.project.quizmasterbackend.payments;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Chooses the gateway once, at startup (see {@link GatewayChoice}): STRIPE when STRIPE_SECRET_KEY and STRIPE_WEBHOOK_SECRET are set,
 * otherwise DEMO with a warning; DEMO is refused when APP_ENV=production, so the application does not start without real payments there.
 */
@Configuration
public class PaymentGatewayConfig {

    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayConfig.class);

    @Bean
    public PaymentGateway paymentGateway(@Value("${app.payments.stripe.secret-key:}") String secretKey,
                                         @Value("${app.payments.stripe.webhook-secret:}") String webhookSecret,
                                         @Value("${app.payments.stripe.connect-country:IN}") String connectCountry,
                                         @Value("${app.env:development}") String appEnv) {
        GatewayChoice.Decision d = GatewayChoice.decide(secretKey, webhookSecret, appEnv);
        if (d.type() == GatewayType.STRIPE) {
            log.info("Payments: Stripe gateway active");
            return new StripeGateway(secretKey, webhookSecret, connectCountry);
        }
        log.warn(d.warning());
        return new DemoGateway();
    }
}
