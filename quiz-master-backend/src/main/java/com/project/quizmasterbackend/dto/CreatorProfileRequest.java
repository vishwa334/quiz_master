package com.project.quizmasterbackend.dto;

import java.util.List;

/**
 * PUT /api/creator/profile replaces the whole profile: a missing optional field clears it. photoKey must be the
 * storageKey of an image the creator uploaded with POST /api/creator/media.
 */
public record CreatorProfileRequest(String displayName, String bio, String photoKey, String qualifications,
                                    List<String> subjects, CreatorLinks links) {
}
