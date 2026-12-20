package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.configurations.JwtUtil;
import com.project.quizmasterbackend.dto.ChangePasswordRequest;
import com.project.quizmasterbackend.dto.JoinRequest;
import com.project.quizmasterbackend.dto.MeResponse;
import com.project.quizmasterbackend.dto.MembershipView;
import com.project.quizmasterbackend.dto.SwitchOrganisationRequest;
import com.project.quizmasterbackend.dto.SwitchOrganisationResponse;
import com.project.quizmasterbackend.dto.UserResponse;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/** The signed-in person's own account: profile with memberships, password, joining a college, switching college. */
@Service
public class AccountService {

    private final UserRepository users;
    private final MembershipRepository memberships;
    private final MembershipService membershipService;
    private final PasswordEncoder encoder;
    private final JwtUtil jwtUtil;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final MediaUrls mediaUrls;
    private final AccountEmails accountEmails;
    private final PublicRateLimiter limiter;
    private final com.project.quizmasterbackend.apisec.DeviceService devices;

    public AccountService(UserRepository users, MembershipRepository memberships, MembershipService membershipService,
                          PasswordEncoder encoder, JwtUtil jwtUtil, AuditService audit, TenantLookup lookup, MediaUrls mediaUrls,
                          AccountEmails accountEmails, PublicRateLimiter limiter, com.project.quizmasterbackend.apisec.DeviceService devices) {
        this.limiter = limiter;
        this.devices = devices;
        this.accountEmails = accountEmails;
        this.mediaUrls = mediaUrls;
        this.users = users;
        this.memberships = memberships;
        this.membershipService = membershipService;
        this.encoder = encoder;
        this.jwtUtil = jwtUtil;
        this.audit = audit;
        this.lookup = lookup;
    }

    @Transactional(readOnly = true)
    public MeResponse me() {
        TenantContext ctx = lookup.context();
        User user = current(ctx);
        return new MeResponse(UserResponse.from(user, mediaUrls.urlOf(user.getPhotoMediaId())), membershipViews(user.getUserId()), ctx.organisationId(), user.isMustChangePassword(), user.isEmailVerified(), user.getPendingEmail());
    }

    /** @return a new token (the old ones stop working with the old password), for the same organisation as the caller's */
    @Transactional
    public String changePassword(ChangePasswordRequest req) {
        TenantContext ctx = lookup.context();
        User user = current(ctx);
        limiter.check("change-password:user:" + user.getUserId(), 10, java.time.Duration.ofMinutes(15));
        if (!encoder.matches(req.currentPassword(), user.getPassword())) {
            throw new FieldValidationException("currentPassword", "is incorrect");
        }
        boolean wasTemporary = user.isMustChangePassword();
        user.setPassword(encoder.encode(req.newPassword()));
        user.setMustChangePassword(false);
        // The temporary password reached the person at this address, so replacing it confirms the address (invited and imported accounts).
        if (wasTemporary && user.getEmailVerifiedAt() == null && AccountEmails.reachable(user)) user.setEmailVerifiedAt(java.time.Instant.now());
        audit.record(user.getUserId(), null, AuditAction.PASSWORD_CHANGED, "USER", user.getUserId(), null);
        accountEmails.passwordChanged(user);
        // Phase 16.4: a new password switches every registered device key off in the same transaction (no effect while the API security layer is off).
        devices.revokeAllForUser(user.getUserId(), "SYSTEM_PASSWORD_CHANGE");
        return jwtUtil.generateToken(user, ctx.organisationId());
    }

    /** An existing user asks to join a college with a department join code (membership PENDING). */
    @Transactional
    public MembershipView requestToJoin(JoinRequest req) {
        User user = current(lookup.context());
        MembershipService.JoinPlan plan = membershipService.planJoin(req.joinCode(), req.joinAs(), req.registrationNo());
        Membership m = membershipService.requestToJoin(user, plan);
        return MembershipView.from(m); // organisation is loaded inside this transaction
    }

    /** New token for another organisation (or none). 403 unless the user has an ACTIVE membership in an ACTIVE organisation. */
    @Transactional(readOnly = true)
    public SwitchOrganisationResponse switchOrganisation(SwitchOrganisationRequest req) {
        User user = current(lookup.context());
        Long target = req.organisationId();
        if (target != null) {
            List<Membership> mine = memberships.findOfUserInOrganisation(user.getUserId(), target);
            TenantContext check = mine.isEmpty() ? null : TenantContext.of(user.getUserId(), mine.get(0).getOrganisation(), mine);
            if (check == null || check.organisationId() == null) {
                throw new AccessDeniedException("No active membership in that organisation");
            }
        }
        return new SwitchOrganisationResponse(jwtUtil.generateToken(user, target), target);
    }

    /** Memberships with organisation and departments in one query. */
    public List<MembershipView> membershipViews(long userId) {
        return memberships.findAllOfUser(userId).stream().map(MembershipView::from).toList();
    }

    private User current(TenantContext ctx) {
        return users.findById(ctx.userId()).orElseThrow(() -> new NotFoundException("User", ctx.userId()));
    }
}
