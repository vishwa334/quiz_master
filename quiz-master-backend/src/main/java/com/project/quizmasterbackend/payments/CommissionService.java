package com.project.quizmasterbackend.payments;

import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.services.AuditService;
import com.project.quizmasterbackend.support.CursorPaging;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The platform's commission: one default rate (percent, starts at 20.00) and an optional override per creator. A payment freezes the rate
 * it was created with, so changing a rate never changes an old sale. The platform's own quizzes carry a 100 % commission.
 */
@Service
public class CommissionService {

    public static final BigDecimal PLATFORM_RATE = new BigDecimal("100.00");

    private final CommissionConfigRepository configs;
    private final UserRepository users;
    private final MembershipRepository memberships;
    private final AuditService audit;

    public CommissionService(CommissionConfigRepository configs, UserRepository users, MembershipRepository memberships, AuditService audit) {
        this.configs = configs;
        this.users = users;
        this.memberships = memberships;
        this.audit = audit;
    }

    /** The rate to freeze on a new sale: 100 for the platform's own quiz, else the creator's override, else the default. */
    @Transactional(readOnly = true)
    public BigDecimal rateFor(Long sellerUserId) {
        if (sellerUserId == null) return PLATFORM_RATE;
        return configs.findBySellerUserId(sellerUserId).map(CommissionConfig::getRate).orElseGet(this::defaultRate);
    }

    @Transactional(readOnly = true)
    public BigDecimal defaultRate() {
        return configs.findDefault().map(CommissionConfig::getRate).orElse(new BigDecimal("20.00"));
    }

    @Transactional(readOnly = true)
    public PaymentViews.CommissionView defaultView() {
        CommissionConfig c = configs.findDefault().orElseThrow(() -> new IllegalStateException("The default commission is missing (migration V16)"));
        return new PaymentViews.CommissionView(null, null, c.getRate(), c.getUpdatedAt(), false);
    }

    @Transactional
    public PaymentViews.CommissionView setDefault(BigDecimal ratePercent, long actorUserId) {
        BigDecimal rate = valid(ratePercent);
        CommissionConfig c = configs.findDefault().orElseThrow(() -> new IllegalStateException("The default commission is missing (migration V16)"));
        BigDecimal before = c.getRate();
        c.setRate(rate);
        c.setUpdatedBy(actorUserId);
        c.setUpdatedAt(Instant.now());
        configs.save(c);
        audit.record(actorUserId, null, AuditAction.COMMISSION_DEFAULT_CHANGED, "COMMISSION", c.getId(), "from=" + before.toPlainString() + ", to=" + rate.toPlainString());
        return defaultView();
    }

    @Transactional(readOnly = true)
    public PaymentViews.CommissionView overrideView(long sellerUserId) {
        CommissionConfig c = configs.findBySellerUserId(sellerUserId).orElseThrow(() -> new NotFoundException("Commission override", sellerUserId));
        return view(c, users.findById(sellerUserId).orElse(null));
    }

    @Transactional
    public PaymentViews.CommissionView setOverride(long sellerUserId, BigDecimal ratePercent, long actorUserId) {
        BigDecimal rate = valid(ratePercent);
        User seller = users.findById(sellerUserId).orElseThrow(() -> new NotFoundException("User", sellerUserId));
        if (!memberships.existsByUser_UserIdAndRole(sellerUserId, com.project.quizmasterbackend.models.MembershipRole.CREATOR)) {
            throw new NotFoundException("Creator", sellerUserId);
        }
        CommissionConfig c = configs.findBySellerUserId(sellerUserId).orElseGet(() -> {
            CommissionConfig n = new CommissionConfig();
            n.setSellerUserId(sellerUserId);
            return n;
        });
        c.setRate(rate);
        c.setUpdatedBy(actorUserId);
        c.setUpdatedAt(Instant.now());
        configs.save(c);
        audit.record(actorUserId, null, AuditAction.COMMISSION_OVERRIDE_SET, "USER", sellerUserId, "rate=" + rate.toPlainString());
        return view(c, seller);
    }

    @Transactional
    public void removeOverride(long sellerUserId, long actorUserId) {
        CommissionConfig c = configs.findBySellerUserId(sellerUserId).orElseThrow(() -> new NotFoundException("Commission override", sellerUserId));
        configs.delete(c);
        audit.record(actorUserId, null, AuditAction.COMMISSION_OVERRIDE_REMOVED, "USER", sellerUserId, "was=" + c.getRate().toPlainString());
    }

    @Transactional(readOnly = true)
    public CursorPage<PaymentViews.CommissionView> overrides(Long cursor, int limit) {
        Specification<CommissionConfig> spec = (root, q, cb) -> cb.isNotNull(root.get("sellerUserId"));
        List<CommissionConfig> rows = CursorPaging.fetch(configs, spec, cursor, limit);
        return CursorPaging.page(rows, limit, CommissionConfig::getId, page -> {
            Map<Long, User> byId = users.findAllById(page.stream().map(CommissionConfig::getSellerUserId).toList()).stream()
                    .collect(Collectors.toMap(User::getUserId, Function.identity()));
            return page.stream().map(c -> view(c, byId.get(c.getSellerUserId()))).toList();
        });
    }

    private static PaymentViews.CommissionView view(CommissionConfig c, User seller) {
        return new PaymentViews.CommissionView(c.getSellerUserId(), seller == null ? null : displayName(seller), c.getRate(), c.getUpdatedAt(), true);
    }

    static String displayName(User u) {
        String first = u.getFirstName() == null ? "" : u.getFirstName().trim();
        String last = u.getLastName() == null ? "" : u.getLastName().trim();
        String name = (first + " " + last).trim();
        return name.isEmpty() ? u.getUsername() : name;
    }

    private static BigDecimal valid(BigDecimal rate) {
        try {
            Money.requireValidRate(rate);
        } catch (IllegalArgumentException e) {
            throw new FieldValidationException("ratePercent", e.getMessage());
        }
        return rate.setScale(2, java.math.RoundingMode.UNNECESSARY);
    }
}
