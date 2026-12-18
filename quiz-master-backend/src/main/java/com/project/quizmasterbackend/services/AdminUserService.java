package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.AdminUserView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Platform admin: look up accounts, suspend and reactivate them. */
@Service
public class AdminUserService {

    private final UserRepository users;
    private final AuditService audit;
    private final TenantLookup lookup;

    public AdminUserService(UserRepository users, AuditService audit, TenantLookup lookup) {
        this.users = users;
        this.audit = audit;
        this.lookup = lookup;
    }

    /** @param status "ACTIVE" or "SUSPENDED" (null = both) */
    @Transactional(readOnly = true)
    public CursorPage<AdminUserView> list(String q, String status, Long cursor, int limit) {
        Boolean active = parseStatus(status);
        Specification<User> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (active != null) p.add(cb.equal(root.get("isActive"), active));
            if (SpecSupport.hasText(q)) {
                String like = SpecSupport.containsPattern(q);
                p.add(cb.or(SpecSupport.containsIgnoreCase(cb, root.get("username"), like),
                        SpecSupport.containsIgnoreCase(cb, root.get("email"), like),
                        SpecSupport.containsIgnoreCase(cb, root.get("firstName"), like),
                        SpecSupport.containsIgnoreCase(cb, root.get("lastName"), like)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        List<User> rows = CursorPaging.fetch(users, spec, "userId", cursor, limit);
        return CursorPaging.page(rows, limit, User::getUserId, page -> page.stream().map(AdminUserView::from).toList());
    }

    @Transactional
    public AdminUserView suspend(long id) {
        long actor = lookup.context().userId();
        if (actor == id) throw new ConflictException("You cannot suspend your own account");
        User u = find(id);
        if (!u.isActive()) throw new ConflictException("Account is already suspended");
        u.setActive(false);
        audit.record(actor, null, AuditAction.USER_SUSPENDED, "USER", id, null);
        return AdminUserView.from(u);
    }

    @Transactional
    public AdminUserView reactivate(long id) {
        long actor = lookup.context().userId();
        User u = find(id);
        if (u.isActive()) throw new ConflictException("Account is not suspended");
        u.setActive(true);
        audit.record(actor, null, AuditAction.USER_REACTIVATED, "USER", id, null);
        return AdminUserView.from(u);
    }

    private User find(long id) {
        return users.findById(id).orElseThrow(() -> new NotFoundException("User", id));
    }

    private static Boolean parseStatus(String status) {
        if (!SpecSupport.hasText(status)) return null;
        return switch (status.trim().toUpperCase(Locale.ROOT)) {
            case "ACTIVE" -> true;
            case "SUSPENDED" -> false;
            default -> throw new IllegalArgumentException("status must be ACTIVE or SUSPENDED");
        };
    }
}
