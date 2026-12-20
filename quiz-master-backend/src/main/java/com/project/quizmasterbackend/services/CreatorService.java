package com.project.quizmasterbackend.services;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.quizmasterbackend.configurations.JwtUtil;
import com.project.quizmasterbackend.dto.CreateCreatorRequest;
import com.project.quizmasterbackend.dto.CreateCreatorResponse;
import com.project.quizmasterbackend.dto.CreatorLinks;
import com.project.quizmasterbackend.dto.CreatorProfileRequest;
import com.project.quizmasterbackend.dto.CreatorProfileView;
import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.dto.PublicCreatorRedirect;
import com.project.quizmasterbackend.dto.PublicCreatorView;
import com.project.quizmasterbackend.dto.SlugAvailabilityView;
import com.project.quizmasterbackend.dto.SlugSuggestionView;
import com.project.quizmasterbackend.email.EmailRequest;
import com.project.quizmasterbackend.email.EmailService;
import com.project.quizmasterbackend.email.MailAfterCommit;
import com.project.quizmasterbackend.exceptions.ApiException;
import com.project.quizmasterbackend.exceptions.FieldValidationException;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.CreatorProfile;
import com.project.quizmasterbackend.models.CreatorSlugHistory;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationStatus;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.CreatorProfileRepository;
import com.project.quizmasterbackend.repository.CreatorSlugHistoryRepository;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.repository.MembershipRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.support.CreatorProfileRules;
import com.project.quizmasterbackend.support.CreatorSlugs;
import com.project.quizmasterbackend.support.SpecSupport;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Individual creators: becoming one, the creator's own profile and public link, and the public profile page.
 * A creator is an INDIVIDUAL organisation (state machine: {@link OrganisationStatus}, ACTIVE and SUSPENDED only)
 * with one ACTIVE CREATOR membership. Every /api/creator method takes the workspace from the TenantContext only.
 */
@Service
public class CreatorService {

    static final String WELCOME_TEMPLATE = "creator-welcome";

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {
    };

    private final OrganisationRepository organisations;
    private final MembershipRepository memberships;
    private final CreatorProfileRepository profiles;
    private final CreatorSlugHistoryRepository history;
    private final MediaAssetRepository media;
    private final UserRepository users;
    private final EmailService emails;
    private final MailAfterCommit mail;
    private final AuditService audit;
    private final TenantLookup lookup;
    private final JwtUtil jwtUtil;
    private final ObjectMapper json;
    private final String publicBaseUrl;

    public CreatorService(OrganisationRepository organisations, MembershipRepository memberships,
                          CreatorProfileRepository profiles, CreatorSlugHistoryRepository history,
                          MediaAssetRepository media, UserRepository users, EmailService emails, MailAfterCommit mail, AuditService audit,
                          TenantLookup lookup, JwtUtil jwtUtil, ObjectMapper json,
                          @Value("${app.public-base-url:http://localhost:3000}") String publicBaseUrl) {
        this.organisations = organisations;
        this.memberships = memberships;
        this.profiles = profiles;
        this.history = history;
        this.media = media;
        this.users = users;
        this.emails = emails;
        this.mail = mail;
        this.audit = audit;
        this.lookup = lookup;
        this.jwtUtil = jwtUtil;
        this.json = json;
        this.publicBaseUrl = publicBaseUrl.replaceAll("/+$", "");
    }

    // ---------------------------------------------------------------- slug helpers (any signed-in user)

    /** A free link derived from the display name (-2, -3... appended on a clash). */
    @Transactional(readOnly = true)
    public SlugSuggestionView suggest(String name) {
        Long own = ownWorkspaceId(lookup.context().userId());
        String slug = CreatorSlugs.suggest(name, s -> problem(s, own) != null);
        return new SlugSuggestionView(slug, true);
    }

    /** Whether the caller could use this link now (for the live check while typing). */
    @Transactional(readOnly = true)
    public SlugAvailabilityView availability(String slug) {
        String s = CreatorSlugs.normalise(slug);
        CreatorSlugs.Problem p = problem(s, ownWorkspaceId(lookup.context().userId()));
        return p == null ? new SlugAvailabilityView(true, null, null) : new SlugAvailabilityView(false, p.name(), p.message());
    }

    // ---------------------------------------------------------------- becoming a creator

    /** New creator workspace (ACTIVE at once) for the signed-in person, with a token already switched into it. */
    @Transactional
    public CreateCreatorResponse become(CreateCreatorRequest req) {
        long userId = lookup.context().userId();
        User user = users.findById(userId).orElseThrow(() -> new NotFoundException("User", userId));
        if (MembershipService.isPlatformAdmin(user)) {
            throw new ApiException(HttpStatus.CONFLICT, "PLATFORM_ADMIN_NOT_ALLOWED",
                    "Platform admin accounts cannot become creators");
        }
        if (memberships.existsByUser_UserIdAndRole(userId, MembershipRole.CREATOR)) {
            throw new ApiException(HttpStatus.CONFLICT, "ALREADY_CREATOR", "You already have a creator profile");
        }
        Map<String, String> errors = CreatorProfileRules.newErrors();
        String displayName = CreatorProfileRules.displayName(req == null ? null : req.displayName(), errors);
        String slug = CreatorSlugs.normalise(req == null ? null : req.slug());
        CreatorSlugs.Problem format = CreatorSlugs.formatProblem(slug);
        if (format != null) errors.put("slug", format.message());
        if (!errors.isEmpty()) throw new FieldValidationException(errors);
        requireFree(slug, null);

        Organisation org = new Organisation();
        org.setType(OrganisationType.INDIVIDUAL);
        org.setName(displayName);
        org.setSlug(slug);
        org.setStatus(OrganisationStatus.ACTIVE);
        org.setDecidedAt(Instant.now());
        org = organisations.save(org);

        Membership m = new Membership();
        m.setUser(user);
        m.setOrganisation(org);
        m.setRole(MembershipRole.CREATOR);
        m.setStatus(MembershipStatus.ACTIVE);
        m.setDecidedAt(Instant.now());
        memberships.save(m);

        CreatorProfile p = new CreatorProfile();
        p.setOrganisationId(org.getId());
        p.setDisplayName(displayName);
        profiles.save(p);

        audit.record(userId, org.getId(), AuditAction.CREATOR_CREATED, "ORGANISATION", org.getId(), "slug=" + slug);
        queueWelcome(user, org, displayName);
        return new CreateCreatorResponse(org.getId(), slug, jwtUtil.generateToken(user, org.getId()));
    }

    private void queueWelcome(User user, Organisation org, String displayName) {
        if (!EmailService.isValidAddress(user.getEmail())) return; // old accounts may have no email
        String recipient = SpecSupport.hasText(user.getFirstName()) ? user.getFirstName().trim() : displayName;
        mail.queue("creator-welcome", () -> emails.queue(new EmailRequest(WELCOME_TEMPLATE,
                Map.of("recipientName", recipient, "publicLink", publicLink(org.getSlug())),
                user.getEmail(), recipient, org.getId(), user.getUserId(), "creator-welcome:" + org.getId())));
    }

    // ---------------------------------------------------------------- the creator's own profile

    @Transactional(readOnly = true)
    public CreatorProfileView profile() {
        long orgId = lookup.organisationId();
        return ownView(organisation(orgId), profile(orgId));
    }

    /** Replaces the whole profile. Every problem found is returned together as a 400 with "fields". */
    @Transactional
    public CreatorProfileView updateProfile(CreatorProfileRequest req) {
        long orgId = lookup.organisationId();
        Organisation org = organisation(orgId);
        CreatorProfile p = profile(orgId);
        Map<String, String> errors = CreatorProfileRules.newErrors();
        String displayName = CreatorProfileRules.displayName(req.displayName(), errors);
        String bio = CreatorProfileRules.text(req.bio(), CreatorProfileRules.MAX_BIO, "bio", errors);
        String qualifications = CreatorProfileRules.text(req.qualifications(), CreatorProfileRules.MAX_QUALIFICATIONS, "qualifications", errors);
        List<String> subjects = CreatorProfileRules.subjects(req.subjects(), errors);
        CreatorLinks in = req.links() == null ? new CreatorLinks(null, null, null) : req.links();
        String website = CreatorProfileRules.websiteUrl(in.website(), errors);
        String youtube = CreatorProfileRules.youtubeUrl(in.youtube(), errors);
        String linkedin = CreatorProfileRules.linkedinUrl(in.linkedin(), errors);
        String photoKey = SpecSupport.hasText(req.photoKey()) ? req.photoKey().trim() : null;
        if (photoKey != null && !media.existsByStorageKeyAndOrganisationId(photoKey, orgId)) {
            errors.put("photoKey", "choose one of your own uploaded images");
        }
        if (!errors.isEmpty()) throw new FieldValidationException(errors);

        p.setDisplayName(displayName);
        p.setBio(bio);
        p.setQualifications(qualifications);
        p.setSubjects(subjects.isEmpty() ? null : writeSubjects(subjects));
        p.setWebsiteUrl(website);
        p.setYoutubeUrl(youtube);
        p.setLinkedinUrl(linkedin);
        p.setPhotoKey(photoKey);
        p.setUpdatedAt(Instant.now());
        org.setName(displayName); // the workspace name follows the display name
        audit.record(lookup.context().userId(), orgId, AuditAction.CREATOR_PROFILE_UPDATED, "ORGANISATION", orgId, null);
        return ownView(org, p);
    }

    /**
     * Changes the public link. Allowed when never changed or 30 whole UTC days after the last change (else 409
     * SLUG_CHANGE_TOO_SOON with data.nextChangeAt). The old link is kept so it redirects and nobody else can take it.
     */
    @Transactional
    public CreatorProfileView changeSlug(String requested) {
        long orgId = lookup.organisationId();
        Organisation org = organisation(orgId);
        CreatorProfile p = profile(orgId);
        String slug = CreatorSlugs.normalise(requested);
        CreatorSlugs.Problem format = CreatorSlugs.formatProblem(slug);
        if (format != null) throw new FieldValidationException("slug", format.message());
        if (slug.equals(org.getSlug())) throw new FieldValidationException("slug", CreatorSlugs.Problem.CURRENT.message());
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        if (!CreatorSlugs.canChange(p.getSlugChangedAt(), today)) {
            LocalDate next = CreatorSlugs.nextChangeDate(p.getSlugChangedAt());
            throw new ApiException(HttpStatus.CONFLICT, "SLUG_CHANGE_TOO_SOON",
                    "The public link can be changed once every " + CreatorSlugs.CHANGE_INTERVAL_DAYS + " days; next change on " + next,
                    Map.of("nextChangeAt", next.toString()));
        }
        requireFree(slug, orgId);

        String old = org.getSlug();
        history.deleteById(slug); // taking back one of your own old links: it is live again, not a redirect
        history.flush();
        CreatorSlugHistory h = new CreatorSlugHistory();
        h.setOldSlug(old);
        h.setOrganisationId(orgId);
        history.save(h);
        org.setSlug(slug);
        p.setSlugChangedAt(Instant.now());
        p.setUpdatedAt(Instant.now());
        audit.record(lookup.context().userId(), orgId, AuditAction.CREATOR_SLUG_CHANGED, "ORGANISATION", orgId, "from=" + old + " to=" + slug);
        organisations.flush();
        return ownView(org, p);
    }

    // ---------------------------------------------------------------- public page

    /**
     * Public profile, an old link (redirect to the current one) or an error: 404 NOT_FOUND for an unknown link,
     * 404 CREATOR_UNAVAILABLE for a suspended creator. Returns PublicCreatorView or PublicCreatorRedirect.
     */
    @Transactional(readOnly = true)
    public Object publicPage(String rawSlug) {
        String slug = CreatorSlugs.normalise(rawSlug);
        Optional<Organisation> live = organisations.findBySlugAndType(slug, OrganisationType.INDIVIDUAL);
        if (live.isPresent()) {
            Organisation org = live.get();
            requireActive(org);
            return publicView(org, profile(org.getId()));
        }
        CreatorSlugHistory old = history.findById(slug).orElseThrow(() -> new NotFoundException("Creator", slug));
        Organisation org = organisation(old.getOrganisationId());
        requireActive(org);
        return new PublicCreatorRedirect(org.getSlug());
    }

    private static void requireActive(Organisation org) {
        if (org.getStatus() != OrganisationStatus.ACTIVE) {
            throw new ApiException(HttpStatus.NOT_FOUND, "CREATOR_UNAVAILABLE", "This creator is not available");
        }
    }

    // ---------------------------------------------------------------- helpers

    /** Null when the link is free for this caller (own = the caller's own creator workspace, if any). */
    private CreatorSlugs.Problem problem(String slug, Long own) {
        CreatorSlugs.Problem format = CreatorSlugs.formatProblem(slug);
        if (format != null) return format;
        Optional<Organisation> live = organisations.findBySlug(slug);
        if (live.isPresent()) return live.get().getId().equals(own) ? CreatorSlugs.Problem.CURRENT : CreatorSlugs.Problem.TAKEN;
        Optional<CreatorSlugHistory> old = history.findById(slug);
        if (old.isPresent() && !old.get().getOrganisationId().equals(own)) return CreatorSlugs.Problem.TAKEN;
        return null;
    }

    private void requireFree(String slug, Long own) {
        CreatorSlugs.Problem p = problem(slug, own);
        if (p == CreatorSlugs.Problem.TAKEN) {
            throw new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", p.message());
        }
        if (p != null) throw new FieldValidationException("slug", p.message());
    }

    private Long ownWorkspaceId(long userId) {
        List<Long> ids = memberships.findCreatorOrganisationIds(userId);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private Organisation organisation(long id) {
        return organisations.findById(id).orElseThrow(() -> new NotFoundException("Creator", id));
    }

    private CreatorProfile profile(long orgId) {
        return profiles.findById(orgId).orElseThrow(() -> new NotFoundException("Creator profile", orgId));
    }

    private String publicLink(String slug) {
        return publicBaseUrl + "/creator/" + slug;
    }

    private static String photoUrl(String key) {
        return key == null ? null : MediaView.URL_PREFIX + key;
    }

    private static String date(Instant at) {
        return at.atZone(ZoneOffset.UTC).toLocalDate().toString();
    }

    private static CreatorLinks links(CreatorProfile p) {
        return new CreatorLinks(p.getWebsiteUrl(), p.getYoutubeUrl(), p.getLinkedinUrl());
    }

    private CreatorProfileView ownView(Organisation org, CreatorProfile p) {
        LocalDate next = CreatorSlugs.nextChangeDate(p.getSlugChangedAt());
        boolean can = CreatorSlugs.canChange(p.getSlugChangedAt(), LocalDate.now(ZoneOffset.UTC));
        return new CreatorProfileView(org.getSlug(), "/creator/" + org.getSlug(), p.getDisplayName(), p.getBio(),
                p.getPhotoKey(), photoUrl(p.getPhotoKey()), p.getQualifications(), readSubjects(p.getSubjects()), links(p),
                can, can || next == null ? null : next.toString(), date(org.getCreatedAt()));
    }

    private PublicCreatorView publicView(Organisation org, CreatorProfile p) {
        return new PublicCreatorView(org.getSlug(), p.getDisplayName(), p.getBio(), photoUrl(p.getPhotoKey()),
                p.getQualifications(), readSubjects(p.getSubjects()), links(p), date(org.getCreatedAt()));
    }

    private String writeSubjects(List<String> subjects) {
        try {
            return json.writeValueAsString(subjects);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not store subjects", e);
        }
    }

    private List<String> readSubjects(String stored) {
        if (stored == null || stored.isBlank()) return List.of();
        try {
            return json.readValue(stored, STRING_LIST);
        } catch (JsonProcessingException e) {
            return List.of();
        }
    }
}
