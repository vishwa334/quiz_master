package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.dto.MediaView;
import com.project.quizmasterbackend.models.MediaAsset;
import com.project.quizmasterbackend.repository.MediaAssetRepository;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Turns media ids (profile photos, college logos) into the public image address, one query for a whole page. */
@Component
public class MediaUrls {

    private final MediaAssetRepository assets;

    public MediaUrls(MediaAssetRepository assets) {
        this.assets = assets;
    }

    /** The public address of the image, or null when there is none. */
    public String urlOf(Long mediaId) {
        if (mediaId == null) return null;
        return assets.findById(mediaId).map(a -> MediaView.URL_PREFIX + a.getStorageKey()).orElse(null);
    }

    /** media id to public address, for the ids that exist (nulls are ignored). */
    public Map<Long, String> urlsOf(Collection<Long> mediaIds) {
        Set<Long> ids = mediaIds.stream().filter(java.util.Objects::nonNull).collect(Collectors.toSet());
        Map<Long, String> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        for (MediaAsset a : assets.findAllById(ids)) out.put(a.getId(), MediaView.URL_PREFIX + a.getStorageKey());
        return out;
    }
}
