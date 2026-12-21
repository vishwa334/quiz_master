package com.project.quizmasterbackend.payments;

import java.util.Locale;

/**
 * Which gateway the application starts with (pure, so it is tested without Spring): STRIPE when both STRIPE_SECRET_KEY and
 * STRIPE_WEBHOOK_SECRET are set, otherwise DEMO. DEMO moves no money, so it is refused outright when APP_ENV is production.
 */
public final class GatewayChoice {

    public record Decision(GatewayType type, String warning) {
    }

    private GatewayChoice() {
    }

    public static boolean isProduction(String appEnv) {
        if (appEnv == null) return false;
        String e = appEnv.trim().toLowerCase(Locale.ROOT);
        return e.equals("production") || e.equals("prod");
    }

    public static Decision decide(String secretKey, String webhookSecret, String appEnv) {
        boolean key = secretKey != null && !secretKey.isBlank();
        boolean hook = webhookSecret != null && !webhookSecret.isBlank();
        if (key && hook) return new Decision(GatewayType.STRIPE, null);
        if (isProduction(appEnv)) {
            throw new IllegalStateException("Payments: APP_ENV=production needs STRIPE_SECRET_KEY and STRIPE_WEBHOOK_SECRET"
                    + " (the DEMO payment mode moves no money and is refused in production)");
        }
        String warning = "Payments run in DEMO mode: no real money moves. Set STRIPE_SECRET_KEY and STRIPE_WEBHOOK_SECRET to use Stripe.";
        if (key != hook) warning += " (Only " + (key ? "STRIPE_SECRET_KEY" : "STRIPE_WEBHOOK_SECRET") + " is set; both are needed.)";
        return new Decision(GatewayType.DEMO, warning);
    }
}
