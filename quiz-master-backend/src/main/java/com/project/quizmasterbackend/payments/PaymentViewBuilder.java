package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.models.Quiz;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.QuizRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Turns payments and refunds into API views for a whole page at once: quizzes, buyers and refunds are loaded in batches, never one by one. */
@Component
public class PaymentViewBuilder {

    private final QuizRepository quizzes;
    private final UserRepository users;
    private final RefundRepository refunds;
    private final JdbcTemplate jdbc;

    public PaymentViewBuilder(QuizRepository quizzes, UserRepository users, RefundRepository refunds, JdbcTemplate jdbc) {
        this.quizzes = quizzes;
        this.users = users;
        this.refunds = refunds;
        this.jdbc = jdbc;
    }

    public Map<Long, Quiz> quizzesOf(Collection<Long> ids) {
        return quizzes.findAllById(new HashSet<>(ids)).stream().collect(Collectors.toMap(Quiz::getQuizId, Function.identity()));
    }

    public Map<Long, User> usersOf(Collection<Long> ids) {
        Set<Long> distinct = new HashSet<>(ids);
        distinct.remove(null);
        if (distinct.isEmpty()) return Map.of();
        return users.findAllById(distinct).stream().collect(Collectors.toMap(User::getUserId, Function.identity()));
    }

    public Map<Long, List<Refund>> refundsOf(Collection<Long> paymentIds) {
        if (paymentIds.isEmpty()) return Map.of();
        Map<Long, List<Refund>> out = new HashMap<>();
        for (Refund r : refunds.findByPaymentIdInOrderByIdDesc(paymentIds)) out.computeIfAbsent(r.getPaymentId(), k -> new java.util.ArrayList<>()).add(r);
        return out;
    }

    public static PaymentViews.RefundView refundView(Refund r) {
        return new PaymentViews.RefundView(r.getId(), r.getAmountPaise(), r.getReason(), r.getStatus(), r.getOrigin(), r.getDecisionNote(),
                r.isOverrideAfterAttempt(), r.getRequestedAt(), r.getDecidedAt(), r.getProcessedAt(), r.getFailureReason());
    }

    /** The buyer's own view of a page of payments. */
    public List<PaymentViews.PaymentView> forBuyer(List<Payment> page) {
        Map<Long, Quiz> quizById = quizzesOf(page.stream().map(Payment::getQuizId).toList());
        Map<Long, List<Refund>> refundsBy = refundsOf(page.stream().map(Payment::getId).toList());
        return page.stream().map(p -> {
            Quiz q = quizById.get(p.getQuizId());
            List<Refund> rs = refundsBy.getOrDefault(p.getId(), List.of());
            boolean requested = rs.stream().anyMatch(r -> r.getStatus() == RefundStatus.REQUESTED);
            boolean inFlight = rs.stream().anyMatch(r -> r.getStatus() == RefundStatus.APPROVED);
            boolean can = p.getStatus().entitles() && !requested && !inFlight && p.refundableRemaining() > 0;
            return new PaymentViews.PaymentView(p.getPublicRef(), p.getQuizId(), q == null ? null : q.getTitle(), q == null ? null : q.getPublicSlug(),
                    p.getAmountPaise(), p.getCurrency(), p.getGateway(), p.getStatus(), p.getRefundedPaise(), p.getCreatedAt(), p.getPaidAt(),
                    p.getFailureReason(), p.getStatus().received(), can, requested, rs.stream().map(PaymentViewBuilder::refundView).toList());
        }).toList();
    }

    /** The admin's view of a page of payments. */
    public List<PaymentViews.AdminPaymentView> forAdmin(List<Payment> page) {
        Map<Long, Quiz> quizById = quizzesOf(page.stream().map(Payment::getQuizId).toList());
        Map<Long, List<Refund>> refundsBy = refundsOf(page.stream().map(Payment::getId).toList());
        List<Long> ids = new java.util.ArrayList<>();
        for (Payment p : page) {
            ids.add(p.getUserId());
            ids.add(p.getSellerUserId());
        }
        Map<Long, User> userById = usersOf(ids);
        return page.stream().map(p -> {
            Quiz q = quizById.get(p.getQuizId());
            User buyer = userById.get(p.getUserId());
            User seller = p.getSellerUserId() == null ? null : userById.get(p.getSellerUserId());
            return new PaymentViews.AdminPaymentView(p.getPublicRef(), p.getQuizId(), q == null ? null : q.getTitle(), p.getUserId(),
                    buyer == null ? null : CommissionService.displayName(buyer), buyer == null ? null : buyer.getEmail(), p.getSellerUserId(),
                    seller == null ? (p.getSellerUserId() == null ? "Quiz Master" : null) : CommissionService.displayName(seller),
                    p.getAmountPaise(), p.getCurrency(), p.getGateway(), p.getStatus(), p.getCommissionRate(), p.getCommissionPaise(),
                    p.getSellerAmountPaise(), p.getRefundedPaise(), p.getCreatedAt(), p.getPaidAt(), p.getFailureReason(),
                    refundsBy.getOrDefault(p.getId(), List.of()).stream().map(PaymentViewBuilder::refundView).toList());
        }).toList();
    }

    /** True when the person has handed in an attempt of the quiz (new exam engine or the old exam page). A running attempt does not count. */
    public boolean attemptSubmitted(long userId, long quizId) {
        Boolean exists = jdbc.queryForObject("select exists (select 1 from quiz_attempt where user_id = ? and quiz_id = ? and status <> 'IN_PROGRESS') "
                + "or exists (select 1 from quiz_results where user_id = ? and quiz_quiz_id = ?)", Boolean.class, userId, quizId, userId, quizId);
        return Boolean.TRUE.equals(exists);
    }
}
