package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.QuizStatus;
import com.project.quizmasterbackend.models.QuizVisibility;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.PublicRateLimiter;
import com.project.quizmasterbackend.services.QuizAccessService;
import com.project.quizmasterbackend.support.QuizAccessPolicy;
import com.project.quizmasterbackend.tenant.QuizViewer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Starts a purchase. The price always comes from the database (the request carries none). One open checkout per person and quiz is
 * reused, so a double click or a refreshed page never creates a second payment; an open one whose price changed or that is older than the
 * gateway session is cancelled and replaced. The commission rate is frozen on the payment when it is created. The gateway is called
 * outside any database transaction.
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    /** A Stripe Checkout session lives 24 hours; an open payment older than this gets a fresh session. */
    static final Duration SESSION_REUSE = Duration.ofHours(23);

    private final QuizRepository quizzes;
    private final UserRepository users;
    private final PaymentRepository payments;
    private final QuizAccessService access;
    private final SellerResolver sellers;
    private final CommissionService commission;
    private final PayoutService payouts;
    private final PaymentGateway gateway;
    private final PaymentLedger ledger;
    private final PublicRateLimiter limiter;
    private final TransactionTemplate tx;
    private final String baseUrl;

    public CheckoutService(QuizRepository quizzes, UserRepository users, PaymentRepository payments, QuizAccessService access, SellerResolver sellers,
                           CommissionService commission, PayoutService payouts, PaymentGateway gateway, PaymentLedger ledger,
                           PublicRateLimiter limiter, PlatformTransactionManager txManager,
                           @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.quizzes = quizzes;
        this.users = users;
        this.payments = payments;
        this.access = access;
        this.sellers = sellers;
        this.commission = commission;
        this.payouts = payouts;
        this.gateway = gateway;
        this.ledger = ledger;
        this.limiter = limiter;
        this.tx = new TransactionTemplate(txManager);
        this.baseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    public PaymentViews.Config config() {
        return new PaymentViews.Config(gateway.type(), gateway.type() == GatewayType.DEMO, "INR");
    }

    /** What was prepared in the first transaction: the payment, and whether the gateway still has to be asked for a session. */
    private record Prepared(Payment payment, boolean needsSession, String title, String email, String cancelledSessionId) {
    }

    public PaymentViews.Checkout checkout(long quizId) {
        QuizViewer viewer = access.viewer();
        if (viewer == null) throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Sign in to buy a quiz.");
        limiter.check("checkout:" + viewer.userId(), 20, Duration.ofMinutes(1));
        Prepared prepared;
        try {
            prepared = tx.execute(s -> prepare(quizId, viewer));
        } catch (DataIntegrityViolationException race) {
            // Two requests created the open checkout at the same moment: the other one won, use its payment.
            prepared = tx.execute(s -> prepare(quizId, viewer));
        }
        if (prepared.cancelledSessionId() != null) gateway.expireCheckout(prepared.cancelledSessionId());
        Payment p = prepared.payment();
        if (!prepared.needsSession()) return view(p);
        return startSession(p, prepared);
    }

    private Prepared prepare(long quizId, QuizViewer viewer) {
        Quiz quiz = quizzes.findById(quizId).orElseThrow(() -> new NotFoundException("Quiz", quizId));
        QuizAccessPolicy.Access acc = access.access(quiz, viewer);
        if (acc == QuizAccessPolicy.Access.NONE || quiz.getStatus() != QuizStatus.PUBLISHED) throw new NotFoundException("Quiz", quizId);
        if (acc == QuizAccessPolicy.Access.STAFF) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ENTITLED", "You manage this quiz, so you do not need to buy it.");
        }
        if (quiz.getPricePaise() <= 0 || quiz.getVisibility() != QuizVisibility.PUBLIC) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_PAID_QUIZ", "This quiz is not for sale.");
        }
        if (payments.hasEntitlement(viewer.userId(), quizId)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_ENTITLED", "You already own this quiz.");
        }
        SellerResolver.Seller seller = sellers.of(quiz);
        if (seller.kind() == SellerResolver.Kind.COLLEGE) {
            throw new ApiException(HttpStatus.CONFLICT, "NOT_PAID_QUIZ", "This quiz is not for sale.");
        }
        User buyer = users.findById(viewer.userId()).orElseThrow(() -> new NotFoundException("User", viewer.userId()));

        String cancelled = null;
        Optional<Payment> open = payments.findOpen(viewer.userId(), quizId);
        if (open.isPresent()) {
            Payment o = open.get();
            boolean fresh = o.getStatus() == PaymentStatus.PENDING && o.getGatewaySessionId() != null
                    && o.getAmountPaise() == quiz.getPricePaise() && o.getCurrency().equals(quiz.getCurrency())
                    && o.getGateway() == gateway.type() && o.getCreatedAt().isAfter(Instant.now().minus(SESSION_REUSE));
            if (fresh) return new Prepared(o, false, quiz.getTitle(), buyer.getEmail(), null);
            cancelled = o.getGatewaySessionId();
            ledger.markCancelled(o, "Replaced by a new checkout");
            payments.flush();
        }

        Payment p = new Payment();
        p.setPublicRef(uniqueRef());
        p.setUserId(viewer.userId());
        p.setQuizId(quizId);
        p.setSellerUserId(seller.userId());
        p.setAmountPaise(quiz.getPricePaise());
        p.setCurrency(quiz.getCurrency());
        p.setGateway(gateway.type());
        BigDecimal rate = commission.rateFor(seller.userId());
        p.setCommissionRate(rate);
        long fee = Money.commission(quiz.getPricePaise(), rate);
        p.setCommissionPaise(fee);
        p.setSellerAmountPaise(quiz.getPricePaise() - fee);
        if (seller.userId() != null) p.setDestinationAccountId(payouts.destinationFor(seller.userId()).orElse(null));
        p.setIdempotencyKey("chk-" + p.getPublicRef());
        payments.saveAndFlush(p);
        return new Prepared(p, true, quiz.getTitle(), buyer.getEmail(), cancelled);
    }

    private PaymentViews.Checkout startSession(Payment p, Prepared prepared) {
        PaymentGateway.CheckoutSession session;
        try {
            session = gateway.createCheckout(new PaymentGateway.CheckoutRequest(p.getPublicRef(), p.getIdempotencyKey(), prepared.title(),
                    p.getAmountPaise(), p.getCurrency(), prepared.email(), p.getDestinationAccountId(), p.getCommissionPaise(),
                    baseUrl + "/payments/" + p.getPublicRef() + "/return", baseUrl + "/payments/" + p.getPublicRef() + "/return?cancelled=1"));
        } catch (PaymentGateway.GatewayException e) {
            log.warn("Checkout {} could not be created: {}", p.getPublicRef(), e.getMessage());
            tx.executeWithoutResult(s -> payments.lockById(p.getId()).ifPresent(locked -> {
                if (locked.getStatus().open()) {
                    locked.moveTo(PaymentStatus.FAILED);
                    locked.setFailureReason("The payment provider could not start the checkout");
                    payments.save(locked);
                }
            }));
            throw new ApiException(HttpStatus.BAD_GATEWAY, "PAYMENT_GATEWAY_ERROR", "The payment provider could not start the checkout. Please try again.");
        }
        Payment saved = tx.execute(s -> {
            Payment locked = payments.lockById(p.getId()).orElseThrow();
            if (locked.getStatus() == PaymentStatus.CREATED) {
                locked.setGatewaySessionId(session.sessionId());
                locked.setCheckoutUrl(session.url());
                if (session.paymentIntentId() != null && locked.getGatewayPaymentIntentId() == null) locked.setGatewayPaymentIntentId(session.paymentIntentId());
                locked.moveTo(PaymentStatus.PENDING);
                return payments.save(locked);
            }
            return locked; // an event already moved it on
        });
        return view(saved);
    }

    private PaymentViews.Checkout view(Payment p) {
        boolean demo = p.getGateway() == GatewayType.DEMO;
        return new PaymentViews.Checkout(p.getPublicRef(), p.getGateway(), demo ? null : p.getCheckoutUrl(), p.getStatus().received(), p.getStatus(),
                p.getAmountPaise(), p.getCurrency());
    }

    private String uniqueRef() {
        for (int i = 0; i < 10; i++) {
            String ref = PaymentRefs.next();
            if (payments.findByPublicRef(ref).isEmpty()) return ref;
        }
        throw new IllegalStateException("Could not create a unique payment reference");
    }
}
