package com.project.quizmasterbackend.dto;

import java.util.List;

/**
 * The creator's own profile (GET and PUT /api/creator/profile). Dates are YYYY-MM-DD (UTC).
 * slugNextChangeAt is null when the public link may be changed now.
 */
public record CreatorProfileView(String slug, String publicPath, String displayName, String bio, String photoKey,
                                 String photoUrl, String qualifications, List<String> subjects, CreatorLinks links,
                                 boolean canChangeSlug, String slugNextChangeAt, String memberSince) {
}
