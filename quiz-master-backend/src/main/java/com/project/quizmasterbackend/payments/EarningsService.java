package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;

/** A creator's earnings: totals (real money and DEMO kept apart) and the list of sales. Only the signed-in creator's own rows are ever read. */
@Service
public class EarningsService {

    private static final PaymentViews.EarningTotals ZERO = new PaymentViews.EarningTotals(0, 0, 0, 0, 0, 0, 0, 0);

    private final JdbcTemplate jdbc;
    private final CreatorEarningRepository earnings;
    private final PaymentRepository payments;
    private final PaymentViewBuilder views;
    private final PaymentGateway gateway;

    public EarningsService(JdbcTemplate jdbc, CreatorEarningRepository earnings, PaymentRepository payments, PaymentViewBuilder views, PaymentGateway gateway) {
        this.jdbc = jdbc;
        this.earnings = earnings;
        this.payments = payments;
        this.views = views;
        this.gateway = gateway;
    }

    @Transactional(readOnly = true)
    public PaymentViews.EarningsSummary summary(long sellerUserId) {
        PaymentViews.EarningTotals[] totals = {ZERO, ZERO};
        jdbc.query("select p.gateway, count(*) sales, coalesce(sum(e.gross_paise),0) gross, coalesce(sum(e.commission_paise),0) commission, "
                + "coalesce(sum(e.net_paise),0) net, coalesce(sum(e.refunded_paise),0) refunded, "
                + "coalesce(sum(case when e.status = 'HELD' then e.net_paise - e.refunded_paise else 0 end),0) held, "
                + "coalesce(sum(case when e.status in ('PENDING','AVAILABLE') then e.net_paise - e.refunded_paise else 0 end),0) pending, "
                + "coalesce(sum(case when e.status = 'PAID_OUT' then e.net_paise - e.refunded_paise else 0 end),0) paid_out "
                + "from creator_earning e join payment p on p.id = e.payment_id where e.seller_user_id = ? group by p.gateway", rs -> {
            PaymentViews.EarningTotals t = new PaymentViews.EarningTotals(rs.getLong("gross"), rs.getLong("commission"), rs.getLong("net"),
                    rs.getLong("refunded"), rs.getLong("held"), rs.getLong("pending"), rs.getLong("paid_out"), rs.getLong("sales"));
            totals["DEMO".equals(rs.getString("gateway")) ? 1 : 0] = t;
        }, sellerUserId);
        return new PaymentViews.EarningsSummary(totals[0], totals[1], gateway.type());
    }

    @Transactional(readOnly = true)
    public CursorPage<PaymentViews.EarningView> list(long sellerUserId, Long cursor, int limit) {
        Specification<CreatorEarning> spec = (root, q, cb) -> cb.equal(root.get("sellerUserId"), sellerUserId);
        List<CreatorEarning> rows = CursorPaging.fetch(earnings, spec, cursor, limit);
        return CursorPaging.page(rows, limit, CreatorEarning::getId, page -> {
            Map<Long, Payment> byId = new java.util.HashMap<>();
            payments.findAllById(page.stream().map(CreatorEarning::getPaymentId).toList()).forEach(p -> byId.put(p.getId(), p));
            Map<Long, Quiz> quizById = views.quizzesOf(byId.values().stream().map(Payment::getQuizId).toList());
            Map<Long, User> buyers = views.usersOf(byId.values().stream().map(Payment::getUserId).toList());
            return page.stream().map(e -> {
                Payment p = byId.get(e.getPaymentId());
                Quiz q = quizById.get(p.getQuizId());
                User b = buyers.get(p.getUserId());
                String first = b == null ? null : (b.getFirstName() == null || b.getFirstName().isBlank() ? b.getUsername() : b.getFirstName().trim());
                return new PaymentViews.EarningView(e.getId(), p.getPublicRef(), p.getQuizId(), q == null ? null : q.getTitle(), first, p.getGateway(),
                        e.getGrossPaise(), e.getCommissionPaise(), e.getNetPaise(), e.getRefundedPaise(), e.getStatus(), p.getPaidAt());
            }).toList();
        });
    }
}
