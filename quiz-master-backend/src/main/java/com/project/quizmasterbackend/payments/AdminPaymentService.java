package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.imports.CsvWriter;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.criteria.Predicate;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Platform admin: all payments (filters, CSV), the finance summary and the settlements. */
@Service
public class AdminPaymentService {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    static final int EXPORT_MAX = 20_000;
    static final int EXPORT_PAGE = 500;

    private final PaymentRepository payments;
    private final SettlementRepository settlements;
    private final PaymentViewBuilder views;
    private final JdbcTemplate jdbc;

    public AdminPaymentService(PaymentRepository payments, SettlementRepository settlements, PaymentViewBuilder views, JdbcTemplate jdbc) {
        this.payments = payments;
        this.settlements = settlements;
        this.views = views;
        this.jdbc = jdbc;
    }

    private static Specification<Payment> filter(PaymentStatus status, GatewayType gateway, Instant from, Instant to) {
        return (root, q, cb) -> {
            List<Predicate> p = new ArrayList<>();
            // A payment that never left CREATED is a half-made checkout; it is not shown in lists.
            if (status != null) p.add(cb.equal(root.get("status"), status));
            else p.add(cb.notEqual(root.get("status"), PaymentStatus.CREATED));
            if (gateway != null) p.add(cb.equal(root.get("gateway"), gateway));
            if (from != null) p.add(cb.greaterThanOrEqualTo(root.<Instant>get("createdAt"), from));
            if (to != null) p.add(cb.lessThan(root.<Instant>get("createdAt"), to));
            return cb.and(p.toArray(new Predicate[0]));
        };
    }

    @Transactional(readOnly = true)
    public CursorPage<PaymentViews.AdminPaymentView> list(PaymentStatus status, GatewayType gateway, Long cursor, int limit) {
        List<Payment> rows = CursorPaging.fetch(payments, filter(status, gateway, null, null), cursor, limit);
        return CursorPaging.page(rows, limit, Payment::getId, views::forAdmin);
    }

    @Transactional(readOnly = true)
    public PaymentViews.AdminPaymentView get(String ref) {
        Payment p = payments.findByPublicRef(ref).orElseThrow(() -> new com.project.quizmasterbackend.exceptions.NotFoundException("Payment", ref));
        return views.forAdmin(List.of(p)).get(0);
    }

    /** CSV of the payments (newest first, at most 20,000 rows, read page by page). Every cell is protected against spreadsheet formulas. */
    @Transactional(readOnly = true)
    public byte[] exportCsv(PaymentStatus status, GatewayType gateway, String from, String to) {
        Instant start = from == null || from.isBlank() ? null : day(from, "from").atStartOfDay(IST).toInstant();
        Instant end = to == null || to.isBlank() ? null : day(to, "to").plusDays(1).atStartOfDay(IST).toInstant();
        CsvWriter csv = new CsvWriter().row("reference", "created", "paid", "status", "gateway", "buyer", "buyer_email", "quiz", "seller", "amount",
                "currency", "commission_rate_percent", "commission", "creator_share", "refunded");
        Long cursor = null;
        int written = 0;
        do {
            List<Payment> rows = CursorPaging.fetch(payments, filter(status, gateway, start, end), cursor, EXPORT_PAGE);
            boolean more = rows.size() > EXPORT_PAGE;
            List<Payment> page = more ? rows.subList(0, EXPORT_PAGE) : rows;
            for (PaymentViews.AdminPaymentView v : views.forAdmin(page)) {
                csv.row(v.ref(), date(v.createdAt()), date(v.paidAt()), v.status().name(), v.gateway().name(), v.buyerName(), v.buyerEmail(), v.quizTitle(),
                        v.sellerName(), Money.plain(v.amountPaise()), v.currency(), v.commissionRate().toPlainString(), Money.plain(v.commissionPaise()),
                        Money.plain(v.sellerAmountPaise()), Money.plain(v.refundedPaise()));
            }
            written += page.size();
            cursor = more ? page.get(page.size() - 1).getId() : null;
        } while (cursor != null && written < EXPORT_MAX);
        return csv.bytesWithBom();
    }

    /** Totals of payments received between two dates (inclusive, Asia/Kolkata days). Default: the last 30 days. Real and DEMO are separate. */
    @Transactional(readOnly = true)
    public PaymentViews.FinanceSummary finance(String from, String to) {
        LocalDate toDay = to == null || to.isBlank() ? LocalDate.now(IST) : day(to, "to");
        LocalDate fromDay = from == null || from.isBlank() ? toDay.minusDays(29) : day(from, "from");
        if (fromDay.isAfter(toDay)) throw new FieldValidationException("from", "The start date is after the end date");
        Timestamp start = Timestamp.from(fromDay.atStartOfDay(IST).toInstant());
        Timestamp end = Timestamp.from(toDay.plusDays(1).atStartOfDay(IST).toInstant());
        PaymentViews.FinanceTotals[] totals = {new PaymentViews.FinanceTotals(0, 0, 0, 0, 0), new PaymentViews.FinanceTotals(0, 0, 0, 0, 0)};
        String sellerRefunded = "round(refunded_paise::numeric * seller_amount_paise / amount_paise)";
        jdbc.query("select gateway, count(*) n, sum(amount_paise) gross, sum(refunded_paise) refunded, "
                + "sum(commission_paise) - sum(refunded_paise - " + sellerRefunded + ") commission, "
                + "sum(seller_amount_paise) - sum(" + sellerRefunded + ") creator_net "
                + "from payment where status in ('PAID','PARTIALLY_REFUNDED','REFUNDED') and paid_at >= ? and paid_at < ? group by gateway", rs -> {
            totals["DEMO".equals(rs.getString("gateway")) ? 1 : 0] = new PaymentViews.FinanceTotals(rs.getLong("n"), rs.getLong("gross"),
                    rs.getLong("refunded"), rs.getLong("commission"), rs.getLong("creator_net"));
        }, start, end);
        return new PaymentViews.FinanceSummary(fromDay.toString(), toDay.toString(), totals[0], totals[1]);
    }

    @Transactional(readOnly = true)
    public CursorPage<PaymentViews.SettlementView> settlements(Long cursor, int limit) {
        List<Settlement> rows = CursorPaging.fetch(settlements, null, cursor, limit);
        return CursorPaging.page(rows, limit, Settlement::getId, page -> {
            Map<Long, User> sellers = views.usersOf(page.stream().map(Settlement::getSellerUserId).toList());
            Map<Long, String> refs = new java.util.HashMap<>();
            payments.findAllById(page.stream().map(Settlement::getPaymentId).filter(java.util.Objects::nonNull).toList()).forEach(p -> refs.put(p.getId(), p.getPublicRef()));
            return page.stream().map(s -> new PaymentViews.SettlementView(s.getId(), s.getSellerUserId(),
                    sellers.get(s.getSellerUserId()) == null ? null : CommissionService.displayName(sellers.get(s.getSellerUserId())),
                    s.getPaymentId() == null ? null : refs.get(s.getPaymentId()), s.getAmountPaise(), s.getGateway(), s.getReference(), s.getStatus(),
                    s.getCreatedAt())).toList();
        });
    }

    private static String date(Instant at) {
        return at == null ? "" : java.time.LocalDate.ofInstant(at, IST).toString();
    }

    private static LocalDate day(String value, String field) {
        try {
            return LocalDate.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new FieldValidationException(field, "Use a date like 2026-12-19");
        }
    }
}
