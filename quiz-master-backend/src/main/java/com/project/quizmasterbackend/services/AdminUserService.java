package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.AdminUserView;
import com.project.quizmasterbackend.dto.CursorPage;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Role;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.RoleRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CursorPaging;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import jakarta.persistence.criteria.Predicate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Platform admin: look up accounts, suspend and reactivate them, and change an account's platform roles (USER, ADMIN).
 * Platform role change, with safeguards: a reason is required; an admin cannot remove their own ADMIN role; the last active ADMIN
 * cannot be removed (checked under a lock, so two admins removing each other at the same moment cannot leave the platform without one);
 * every change is audited and the person is emailed (a critical notice).
 */
@Service
public class AdminUserService {

    private final UserRepository users;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final RoleRepository roles;
    private final JdbcTemplate jdbc;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final String publicBaseUrl;
    private final com.project.quizmasterbackend.apisec.DeviceService devices;

    public AdminUserService(UserRepository users, AuditService audit, TenantLookup lookup, RoleRepository roles, JdbcTemplate jdbc,
                            EmailService emails, MailAfterCommit mail, @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl,
                            com.project.quizmasterbackend.apisec.DeviceService devices) {
        this.devices = devices;
        this.users = users;
        this.audit = audit;
        this.lookup = lookup;
        this.roles = roles;
        this.jdbc = jdbc;
        this.emails = emails;
        this.mail = mail;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    static final String ADMIN = "ADMIN";
    static final String USER = "USER";
    private static final long ROLE_LOCK = 0x524F4C4500000013L;
    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    /** Sets the platform roles of an account (USER is always kept). 409 CANNOT_REMOVE_OWN_ADMIN, 409 LAST_ADMIN, 409 NO_CHANGE. */
    @Transactional
    public AdminUserView changePlatformRoles(long id, List<String> requested, String reason) {
        long actor = lookup.context().userId();
        String why = reason == null ? "" : reason.trim();
        if (why.isEmpty()) throw new FieldValidationException("reason", "Say why the roles are changed");
        if (why.length() > 500) throw new FieldValidationException("reason", "Use at most 500 characters");
        Set<String> known = new HashSet<>();
        for (Role r : roles.findAll()) known.add(r.getRoleName());
        Set<String> wanted = new TreeSet<>();
        for (String r : requested == null ? List.<String>of() : requested) {
            String name = r == null ? "" : r.trim().toUpperCase(Locale.ROOT);
            if (!known.contains(name)) throw new FieldValidationException("roles", "\"" + (r == null ? "" : r.trim()) + "\" is not a platform role");
            wanted.add(name);
        }
        wanted.add(USER);

        // One role change at a time across the platform: the "last admin" count below must not race with another change.
        jdbc.query("select pg_advisory_xact_lock(?)", rs -> {
        }, ROLE_LOCK);
        User target = find(id);
        Set<String> before = new TreeSet<>();
        for (Role r : target.getRoles() == null ? Set.<Role>of() : target.getRoles()) before.add(r.getRoleName());
        Set<String> added = new TreeSet<>(wanted);
        added.removeAll(before);
        Set<String> removed = new TreeSet<>(before);
        removed.removeAll(wanted);
        if (added.isEmpty() && removed.isEmpty()) throw new ApiException(HttpStatus.CONFLICT, "NO_CHANGE", "The account already has exactly these roles.");
        if (removed.contains(ADMIN)) {
            if (actor == id) throw new ApiException(HttpStatus.CONFLICT, "CANNOT_REMOVE_OWN_ADMIN", "You cannot remove your own administrator role. Ask another administrator.");
            Integer others = jdbc.queryForObject("select count(*) from users u join user_role ur on ur.user_id = u.user_id "
                    + "where ur.role_id = 'ADMIN' and u.is_active and u.user_id <> ?", Integer.class, id);
            if (others == null || others == 0) {
                throw new ApiException(HttpStatus.CONFLICT, "LAST_ADMIN", "This is the last active administrator. Make someone else an administrator first.");
            }
        }
        Set<Role> next = new LinkedHashSet<>();
        for (String name : wanted) next.add(roles.findById(name).orElseThrow());
        target.setRoles(next);
        users.save(target);
        audit.record(actor, null, AuditAction.PLATFORM_ROLES_CHANGED, "USER", id,
                "added=" + added + ", removed=" + removed + ", reason=" + why);
        if (AccountEmails.reachable(target)) {
            mail.queue("platform-role-changed", () -> emails.queue(new EmailRequest("platform-role-changed", Map.of("recipientName", AccountEmails.nameOf(target),
                    "changedOn", LocalDate.now(IST).toString(), "rolesText", rolesText(wanted), "reasonText", why,
                    "loginLink", publicBaseUrl + "/login"), target.getEmail(), AccountEmails.nameOf(target), null, actor, null)));
        }
        return AdminUserView.from(target);
    }

    private static String rolesText(Set<String> names) {
        List<String> out = new ArrayList<>();
        for (String n : names) out.add(ADMIN.equals(n) ? "platform administrator" : "member");
        return String.join(", ", out);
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
        // Phase 16.4: a suspended account loses its registered device keys (no effect while the API security layer is off).
        devices.revokeAllForUser(id, "SYSTEM_ACCOUNT_DISABLED");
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
