package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.services.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Creator earnings and settlements, written in the transaction of the payment event that causes them. A sale to a creator whose payout
 * account is ready is paid straight to them (Stripe destination charge: PENDING until the transfer event, DEMO: PAID_OUT at once with a
 * simulated settlement); otherwise the earning is HELD until the account is ready, then released with a transfer.
 */
@Service
public class EarningsLedger {

    private static final Logger log = LoggerFactory.getLogger(EarningsLedger.class);

    private final CreatorEarningRepository earnings;
    private final SettlementRepository settlements;
    private final PaymentRepository payments;
    private final PaymentGateway gateway;
    private final AuditService audit;

    public EarningsLedger(CreatorEarningRepository earnings, SettlementRepository settlements, PaymentRepository payments,
                          PaymentGateway gateway, AuditService audit) {
        this.earnings = earnings;
        this.settlements = settlements;
        this.payments = payments;
        this.gateway = gateway;
        this.audit = audit;
    }

    /** The earning of a freshly paid sale of a creator's quiz (no earning for the platform's own quizzes). */
    @Transactional
    public Optional<CreatorEarning> open(Payment p, boolean sellerReady) {
        if (p.getSellerUserId() == null) return Optional.empty();
        CreatorEarning e = new CreatorEarning();
        e.setPaymentId(p.getId());
        e.setSellerUserId(p.getSellerUserId());
        e.setGrossPaise(p.getAmountPaise());
        e.setCommissionPaise(p.getCommissionPaise());
        e.setNetPaise(p.getSellerAmountPaise());
        if (p.getDestinationAccountId() != null) {
            e.setStatus(EarningStatus.PENDING); // the gateway pays the creator directly; the transfer event settles it
        } else if (sellerReady && p.getGateway() == GatewayType.DEMO) {
            e.setStatus(EarningStatus.PAID_OUT);
            if (p.getSellerAmountPaise() > 0) settle(p, p.getSellerAmountPaise(), "demo-" + p.getPublicRef(), SettlementStatus.SIMULATED);
        } else {
            e.setStatus(EarningStatus.HELD);
        }
        return Optional.of(earnings.save(e));
    }

    /** A transfer event of the gateway for a destination charge: records the settlement once and marks the earning paid out. */
    @Transactional
    public void transferCreated(Payment p, String reference, long amountPaise) {
        if (p.getSellerUserId() == null || settlements.existsByReference(reference)) return;
        if (amountPaise > 0) settle(p, amountPaise, reference, SettlementStatus.PAID);
        earnings.findByPaymentId(p.getId()).ifPresent(e -> {
            if (e.getStatus() == EarningStatus.PENDING || e.getStatus() == EarningStatus.AVAILABLE) {
                e.moveTo(EarningStatus.PAID_OUT);
                earnings.save(e);
            }
        });
    }

    /**
     * The creator's payout account became ready: every HELD earning is transferred to it (STRIPE) or settled in the demo. An earning the
     * gateway could not transfer stays HELD and is tried again the next time the account updates.
     *
     * @return how many earnings were released
     */
    @Transactional
    public int release(long sellerUserId, String accountId) {
        List<CreatorEarning> held = earnings.findBySellerUserIdAndStatus(sellerUserId, EarningStatus.HELD);
        int released = 0;
        long total = 0;
        for (CreatorEarning e : held) {
            Payment p = payments.findById(e.getPaymentId()).orElse(null);
            if (p == null) continue;
            long amount = e.getNetPaise() - e.getRefundedPaise();
            try {
                if (amount > 0) {
                    String reference = p.getGateway() == GatewayType.DEMO ? "demo-" + p.getPublicRef()
                            : gateway.transfer(new PaymentGateway.TransferCommand(accountId, amount, p.getCurrency(), "release-" + e.getId(), p.getPublicRef()));
                    settle(p, amount, reference, p.getGateway() == GatewayType.DEMO ? SettlementStatus.SIMULATED : SettlementStatus.PAID);
                }
                e.moveTo(EarningStatus.PAID_OUT);
                earnings.save(e);
                released++;
                total += amount;
            } catch (PaymentGateway.GatewayException ex) {
                log.warn("Earning {} could not be released yet: {}", e.getId(), ex.getMessage());
            }
        }
        if (released > 0) {
            audit.record(null, null, AuditAction.EARNINGS_RELEASED, "USER", sellerUserId, "earnings=" + released + ", paise=" + total);
        }
        return released;
    }

    /** A refund was processed: the creator's share of everything refunded so far is taken back (a full refund reverses the earning). */
    @Transactional
    public void onRefund(Payment p) {
        earnings.findByPaymentId(p.getId()).ifPresent(e -> {
            long share = Money.sellerShareOfRefunded(p.getRefundedPaise(), p.getAmountPaise(), p.getSellerAmountPaise());
            e.setRefundedPaise(Math.min(share, e.getNetPaise()));
            if (p.getStatus() == PaymentStatus.REFUNDED) e.moveTo(EarningStatus.REVERSED);
            else e.setUpdatedAt(java.time.Instant.now());
            earnings.save(e);
        });
    }

    /** The reference of the transfer made when this payment's held earning was released (null for destination charges and demo). */
    @Transactional(readOnly = true)
    public Optional<String> releasedTransferOf(Payment p) {
        if (p.getDestinationAccountId() != null || p.getGateway() != GatewayType.STRIPE) return Optional.empty();
        return earnings.findByPaymentId(p.getId()).filter(e -> e.getStatus() == EarningStatus.PAID_OUT)
                .flatMap(e -> settlementReference(p.getId()));
    }

    private Optional<String> settlementReference(long paymentId) {
        return settlements.findAll((root, q, cb) -> cb.and(cb.equal(root.get("paymentId"), paymentId), cb.equal(root.get("status"), SettlementStatus.PAID)))
                .stream().map(Settlement::getReference).findFirst();
    }

    private void settle(Payment p, long amount, String reference, SettlementStatus status) {
        Settlement s = new Settlement();
        s.setSellerUserId(p.getSellerUserId());
        s.setPaymentId(p.getId());
        s.setAmountPaise(amount);
        s.setGateway(p.getGateway());
        s.setReference(reference);
        s.setStatus(status);
        settlements.save(s);
        audit.record(null, null, AuditAction.SETTLEMENT_RECORDED, "PAYMENT", p.getId(), "reference=" + reference + ", paise=" + amount + ", status=" + status);
    }
}
