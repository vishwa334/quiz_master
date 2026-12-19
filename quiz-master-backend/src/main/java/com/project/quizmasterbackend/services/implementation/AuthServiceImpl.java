package com.project.quizmasterbackend.services.implementation;

import com.project.quizmasterbackend.dto.MembershipView;
import com.project.quizmasterbackend.dto.RegisterRequest;
import com.project.quizmasterbackend.dto.UserResponse;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.project.quizmasterbackend.configurations.JwtUtil;
import com.project.quizmasterbackend.models.LoginRequest;
import com.project.quizmasterbackend.models.LoginResponse;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.services.AuthService;
import com.project.quizmasterbackend.services.MediaUrls;
import com.project.quizmasterbackend.services.MembershipService;
import com.project.quizmasterbackend.services.EmailVerificationService;
import com.project.quizmasterbackend.services.UserProvisioningService;
import com.project.quizmasterbackend.support.SpecSupport;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class AuthServiceImpl implements AuthService {

    private final UserProvisioningService provisioning;
    private final MembershipService membershipService;
    private final MembershipRepository membershipRepository;
    private final UserDetailsServiceImpl userDetailsServiceImpl;
    private final JwtUtil jwtUtil;
    private final AuthenticationManager authenticationManager;
    private final MediaUrls mediaUrls;
    private final EmailVerificationService verification;

    public AuthServiceImpl(UserProvisioningService provisioning, MembershipService membershipService,
                           MembershipRepository membershipRepository, UserDetailsServiceImpl userDetailsServiceImpl,
                           JwtUtil jwtUtil, AuthenticationManager authenticationManager, MediaUrls mediaUrls,
                           EmailVerificationService verification) {
        this.verification = verification;
        this.mediaUrls = mediaUrls;
        this.provisioning = provisioning;
        this.membershipService = membershipService;
        this.membershipRepository = membershipRepository;
        this.userDetailsServiceImpl = userDetailsServiceImpl;
        this.jwtUtil = jwtUtil;
        this.authenticationManager = authenticationManager;
    }

    /** New account (USER role). With a join code it also asks to join that department's college (PENDING). */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public UserResponse registerUserService(RegisterRequest request) throws Exception {
        MembershipService.JoinPlan plan = SpecSupport.hasText(request.getJoinCode())
                ? membershipService.planJoin(request.getJoinCode(), request.getJoinAs(), request.getRegistrationNo())
                : null;
        User user = provisioning.createWithPassword(request.getFirstName(), request.getLastName(), request.getEmail(),
                request.getUsername(), request.getPhoneNumber(), request.getPassword());
        if (plan != null) membershipService.requestToJoin(user, plan);
        verification.onRegistered(user, null); // soft verification: the person signs in at once and is asked to confirm the address
        return UserResponse.from(user);
    }

    /** "username" may hold the username or the email. The token carries "org" when exactly one active college applies. */
    @Override
    @Transactional(readOnly = true)
    public LoginResponse loginUserService(LoginRequest loginRequest) throws Exception {
        // BadCredentialsException / DisabledException are turned into 401 by GlobalExceptionHandler.
        authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(loginRequest.getUsername(), loginRequest.getPassword()));
        User user = (User) userDetailsServiceImpl.loadUserByUsername(loginRequest.getUsername());
        List<MembershipView> memberships = membershipRepository.findAllOfUser(user.getUserId()).stream()
                .map(MembershipView::from).toList();
        Set<Long> activeOrgs = memberships.stream()
                .filter(m -> m.status() == MembershipStatus.ACTIVE && m.organisationStatus() == OrganisationStatus.ACTIVE)
                .map(MembershipView::organisationId).collect(Collectors.toSet());
        Long activeOrganisationId = activeOrgs.size() == 1 ? activeOrgs.iterator().next() : null;
        String token = jwtUtil.generateToken(user, activeOrganisationId);
        return new LoginResponse(UserResponse.from(user, mediaUrls.urlOf(user.getPhotoMediaId())), token, memberships, activeOrganisationId, user.isMustChangePassword(), user.isEmailVerified());
    }
}
