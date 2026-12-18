package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.models.MediaAsset;

import java.time.Instant;

/** A media library entry. "url" is the public address of the image; content uses storageKey. */
public record MediaView(Long id, String storageKey, String url, String originalName, String contentType,
                        long sizeBytes, Integer width, Integer height, Instant uploadedAt) {

    public static final String URL_PREFIX = "/api/public/media/";

    public static MediaView from(MediaAsset m) {
        return new MediaView(m.getId(), m.getStorageKey(), URL_PREFIX + m.getStorageKey(), m.getOriginalName(),
                m.getContentType(), m.getSizeBytes(), m.getWidth(), m.getHeight(), m.getUploadedAt());
    }
}
