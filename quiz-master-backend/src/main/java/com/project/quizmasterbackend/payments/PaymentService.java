package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** What a buyer (or an admin) can read about payments, plus the demo confirmation. A payment of another person is a 404, never a 403. */
@Service
public class PaymentService {

    private final PaymentRepository payments;
    private final PaymentViewBuilder views;
    private final PaymentLedger ledger;
    private final PaymentGateway gateway;

    public PaymentService(PaymentRepository payments, PaymentViewBuilder views, PaymentLedger ledger, PaymentGateway gateway) {
        this.payments = payments;
        this.views = views;
        this.ledger = ledger;
        this.gateway = gateway;
    }

    @Transactional(readOnly = true)
    public PaymentViews.PaymentView get(String ref, long viewerUserId, boolean admin) {
        Payment p = payments.findByPublicRef(ref).orElseThrow(() -> new NotFoundException("Payment", ref));
        if (!admin && p.getUserId() != viewerUserId) throw new NotFoundException("Payment", ref);
        return views.forBuyer(List.of(p)).get(0);
    }

    @Transactional(readOnly = true)
    public CursorPage<PaymentViews.PaymentView> mine(long userId, Long cursor, int limit) {
        Specification<Payment> spec = (root, q, cb) -> cb.and(cb.equal(root.get("userId"), userId),
                cb.notEqual(root.get("status"), PaymentStatus.CREATED));
        List<Payment> rows = CursorPaging.fetch(payments, spec, cursor, limit);
        return CursorPaging.page(rows, limit, Payment::getId, views::forBuyer);
    }

    /** DEMO only (a 404 under any other gateway): the buyer confirms their own pending payment, and it becomes PAID. */
    @Transactional
    public PaymentViews.PaymentView completeDemo(String ref, long userId) {
        if (gateway.type() != GatewayType.DEMO) throw new NotFoundException("Payment", ref);
        Payment p = payments.lockByPublicRef(ref).orElseThrow(() -> new NotFoundException("Payment", ref));
        if (p.getUserId() != userId || p.getGateway() != GatewayType.DEMO) throw new NotFoundException("Payment", ref);
        if (p.getStatus().received()) return views.forBuyer(List.of(p)).get(0);
        if (p.getStatus() != PaymentStatus.PENDING && p.getStatus() != PaymentStatus.CREATED) {
            throw new ApiException(HttpStatus.CONFLICT, "PAYMENT_NOT_PENDING", "This payment can no longer be completed. Start a new checkout.");
        }
        ledger.markPaid(p, null);
        return views.forBuyer(List.of(p)).get(0);
    }
}
