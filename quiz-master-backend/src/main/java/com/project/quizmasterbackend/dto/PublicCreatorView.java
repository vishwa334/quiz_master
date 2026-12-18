package com.project.quizmasterbackend.dto;

import java.util.List;

/** What anyone may see of a creator. Never contains an email address, a user id or an organisation id. */
public record PublicCreatorView(String slug, String displayName, String bio, String photoUrl, String qualifications,
                                List<String> subjects, CreatorLinks links, String memberSince) {
}
