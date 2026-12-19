package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;

/**
 * A creator's payout account (Stripe Connect Express with hosted onboarding, or a simulated one in DEMO). "Ready" means the gateway says
 * charges are enabled for the account of the gateway now in use. Becoming ready releases the creator's HELD earnings and sends the
 * payout-account-ready email.
 */
@Service
public class PayoutService {

    private static final Logger log = LoggerFactory.getLogger(PayoutService.class);

    private final PayoutAccountRepository accounts;
    private final UserRepository users;
    private final PaymentGateway gateway;
    private final EarningsLedger ledger;
    private final PaymentEmails emails;
    private final AuditService audit;
    private final String baseUrl;

    public PayoutService(PayoutAccountRepository accounts, UserRepository users, PaymentGateway gateway, EarningsLedger ledger,
                         PaymentEmails emails, AuditService audit, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.accounts = accounts;
        this.users = users;
        this.gateway = gateway;
        this.ledger = ledger;
        this.emails = emails;
        this.audit = audit;
        this.baseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public GatewayType gatewayType() {
        return gateway.type();
    }

    /** True when sales of this creator can be paid to them now. */
    @Transactional(readOnly = true)
    public boolean ready(long sellerUserId) {
        return accounts.findById(sellerUserId).map(a -> a.getGateway() == gateway.type() && a.isChargesEnabled()).orElse(false);
    }

    /** The connected account to charge to (STRIPE and ready), else empty. */
    @Transactional(readOnly = true)
    public Optional<String> destinationFor(long sellerUserId) {
        if (gateway.type() != GatewayType.STRIPE) return Optional.empty();
        return accounts.findById(sellerUserId).filter(a -> a.getGateway() == GatewayType.STRIPE && a.isChargesEnabled()).map(PayoutAccount::getStripeAccountId);
    }

    /** The creator's account status; while it is not ready on Stripe, the gateway is asked for its latest state first. */
    @Transactional
    public PaymentViews.PayoutAccountView view(long sellerUserId) {
        PayoutAccount a = accounts.findById(sellerUserId).orElse(null);
        if (a != null && gateway.type() == GatewayType.STRIPE && a.getGateway() == GatewayType.STRIPE && !a.isChargesEnabled()) {
            try {
                apply(a, gateway.accountStatus(a.getStripeAccountId()));
            } catch (PaymentGateway.GatewayException e) {
                log.warn("Payout account status could not be refreshed: {}", e.getMessage());
            }
        }
        return toView(a);
    }

    @Transactional
    public PaymentViews.OnboardingView startOnboarding(long sellerUserId) {
        User user = users.findById(sellerUserId).orElseThrow();
        PayoutAccount a = accounts.findById(sellerUserId).orElse(null);
        if (a != null && a.getGateway() != gateway.type()) {
            accounts.delete(a);
            accounts.flush();
            a = null;
        }
        boolean created = a == null;
        try {
            if (gateway.type() == GatewayType.DEMO) {
                if (a == null) a = newAccount(sellerUserId, gateway.createConnectedAccount(user.getEmail(), sellerUserId));
                apply(a, gateway.accountStatus(a.getStripeAccountId()));
                if (created) audit.record(sellerUserId, null, AuditAction.PAYOUT_ACCOUNT_STARTED, "USER", sellerUserId, "gateway=DEMO");
                return new PaymentViews.OnboardingView(null, true, toView(a));
            }
            if (a == null) {
                a = newAccount(sellerUserId, gateway.createConnectedAccount(user.getEmail(), sellerUserId));
                audit.record(sellerUserId, null, AuditAction.PAYOUT_ACCOUNT_STARTED, "USER", sellerUserId, "gateway=STRIPE");
            }
            String url = gateway.onboardingLink(a.getStripeAccountId(), baseUrl + "/creator/earnings?payout=done", baseUrl + "/creator/earnings?payout=retry");
            return new PaymentViews.OnboardingView(url, false, toView(a));
        } catch (PaymentGateway.GatewayException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "PAYMENT_GATEWAY_ERROR", "The payment provider could not start the payout setup. Please try again.");
        }
    }

    /** account.updated from the gateway. Unknown accounts are ignored. */
    @Transactional
    public void accountUpdated(String stripeAccountId, boolean charges, boolean payouts, boolean details) {
        accounts.findByStripeAccountId(stripeAccountId).ifPresent(a -> apply(a, new PaymentGateway.AccountStatus(charges, payouts, details)));
    }

    private PayoutAccount newAccount(long sellerUserId, String stripeAccountId) {
        PayoutAccount a = new PayoutAccount();
        a.setSellerUserId(sellerUserId);
        a.setGateway(gateway.type());
        a.setStripeAccountId(stripeAccountId);
        return accounts.save(a);
    }

    private void apply(PayoutAccount a, PaymentGateway.AccountStatus s) {
        boolean wasReady = a.isChargesEnabled();
        boolean changed = a.isChargesEnabled() != s.chargesEnabled() || a.isPayoutsEnabled() != s.payoutsEnabled() || a.isDetailsSubmitted() != s.detailsSubmitted();
        a.setChargesEnabled(s.chargesEnabled());
        a.setPayoutsEnabled(s.payoutsEnabled());
        a.setDetailsSubmitted(s.detailsSubmitted());
        a.setUpdatedAt(Instant.now());
        accounts.save(a);
        if (changed) {
            audit.record(null, null, AuditAction.PAYOUT_ACCOUNT_UPDATED, "USER", a.getSellerUserId(),
                    "charges=" + s.chargesEnabled() + ", payouts=" + s.payoutsEnabled() + ", details=" + s.detailsSubmitted());
        }
        if (s.chargesEnabled() && !wasReady) {
            emails.payoutReady(a.getSellerUserId(), a.getGateway() == GatewayType.DEMO);
        }
        if (s.chargesEnabled()) ledger.release(a.getSellerUserId(), a.getStripeAccountId());
    }

    private PaymentViews.PayoutAccountView toView(PayoutAccount a) {
        if (a == null || a.getGateway() != gateway.type()) {
            return new PaymentViews.PayoutAccountView(gateway.type(), "NOT_STARTED", false, false, false, null);
        }
        String id = a.getStripeAccountId();
        String hint = id.length() > 4 ? "..." + id.substring(id.length() - 4) : id;
        return new PaymentViews.PayoutAccountView(a.getGateway(), a.isChargesEnabled() ? "READY" : "PENDING", a.isChargesEnabled(),
                a.isPayoutsEnabled(), a.isDetailsSubmitted(), hint);
    }
}
