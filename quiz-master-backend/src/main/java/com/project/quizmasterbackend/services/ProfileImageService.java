package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.ProfileImageView;
import com.project.quizmasterbackend.exceptions.NotFoundException;
import com.project.quizmasterbackend.models.AuditAction;
import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.models.MediaPurpose;
import com.project.quizmasterbackend.models.Organisation;
import com.project.quizmasterbackend.models.OrganisationType;
import com.project.quizmasterbackend.models.User;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import com.project.quizmasterbackend.repository.OrganisationRepository;
import com.project.quizmasterbackend.repository.UserRepository;
import com.project.quizmasterbackend.tenant.TenantContext;
import com.project.quizmasterbackend.tenant.TenantLookup;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/**
 * Every signed-in person's profile photo and each college's logo. The image rules are the media library's (type from the file's
 * bytes, 2 MB, no SVG). Replacing or removing deletes the old image and its file. A person changes only their own photo; a
 * college admin changes only the logo of the college in their token (never an id from the request).
 */
@Service
public class ProfileImageService {

    private final MediaService media;
    private final MediaAssetRepository assets;
    private final UserRepository users;
    private final OrganisationRepository organisations;
    private final MediaUrls urls;
    private final AuditService audit;
    private final TenantLookup lookup;

    public ProfileImageService(MediaService media, MediaAssetRepository assets, UserRepository users,
                               OrganisationRepository organisations, MediaUrls urls, AuditService audit, TenantLookup lookup) {
        this.media = media;
        this.assets = assets;
        this.users = users;
        this.organisations = organisations;
        this.urls = urls;
        this.audit = audit;
        this.lookup = lookup;
    }

    @Transactional
    public ProfileImageView setPhoto(MultipartFile file) {
        TenantContext ctx = lookup.context();
        User user = users.findById(ctx.userId()).orElseThrow(() -> new NotFoundException("User", ctx.userId()));
        MediaAsset created = media.storeProfileImage(file, null, MediaPurpose.PROFILE_PHOTO);
        MediaAsset old = user.getPhotoMediaId() == null ? null : assets.findById(user.getPhotoMediaId()).orElse(null);
        user.setPhotoMediaId(created.getId());
        users.saveAndFlush(user);
        media.deleteAsset(old);
        audit.record(user.getUserId(), ctx.organisationId(), AuditAction.PROFILE_PHOTO_CHANGED, "USER", user.getUserId(), "set");
        return new ProfileImageView(urls.urlOf(created.getId()));
    }

    @Transactional
    public ProfileImageView removePhoto() {
        TenantContext ctx = lookup.context();
        User user = users.findById(ctx.userId()).orElseThrow(() -> new NotFoundException("User", ctx.userId()));
        MediaAsset old = user.getPhotoMediaId() == null ? null : assets.findById(user.getPhotoMediaId()).orElse(null);
        if (old != null) {
            user.setPhotoMediaId(null);
            users.saveAndFlush(user);
            media.deleteAsset(old);
            audit.record(user.getUserId(), ctx.organisationId(), AuditAction.PROFILE_PHOTO_CHANGED, "USER", user.getUserId(), "removed");
        }
        return new ProfileImageView(null);
    }

    @Transactional
    public ProfileImageView setLogo(MultipartFile file) {
        Organisation org = collegeOfToken();
        MediaAsset created = media.storeProfileImage(file, org.getId(), MediaPurpose.ORG_LOGO);
        MediaAsset old = org.getLogoMediaId() == null ? null : assets.findById(org.getLogoMediaId()).orElse(null);
        org.setLogoMediaId(created.getId());
        organisations.saveAndFlush(org);
        media.deleteAsset(old);
        audit.record(lookup.context().userId(), org.getId(), AuditAction.ORG_LOGO_CHANGED, "ORGANISATION", org.getId(), "set");
        return new ProfileImageView(urls.urlOf(created.getId()));
    }

    @Transactional
    public ProfileImageView removeLogo() {
        Organisation org = collegeOfToken();
        MediaAsset old = org.getLogoMediaId() == null ? null : assets.findById(org.getLogoMediaId()).orElse(null);
        if (old != null) {
            org.setLogoMediaId(null);
            organisations.saveAndFlush(org);
            media.deleteAsset(old);
            audit.record(lookup.context().userId(), org.getId(), AuditAction.ORG_LOGO_CHANGED, "ORGANISATION", org.getId(), "removed");
        }
        return new ProfileImageView(null);
    }

    /** The college of the caller's token (403 when it is not a college). */
    private Organisation collegeOfToken() {
        long orgId = lookup.organisationId();
        Organisation org = organisations.findById(orgId).orElseThrow(() -> new NotFoundException("Organisation", orgId));
        if (org.getType() != OrganisationType.COLLEGE) throw new AccessDeniedException("Only a college has a logo");
        return org;
    }
}
