package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

/** Admin view of one section: the draft, what is published, and who changed what when. */
public record SiteSectionView(String page, String section, JsonNode draft, JsonNode published, int publishedVersion,
                              boolean hasUnpublishedChanges, Instant updatedAt, String updatedBy,
                              Instant publishedAt, String publishedBy) {
}
