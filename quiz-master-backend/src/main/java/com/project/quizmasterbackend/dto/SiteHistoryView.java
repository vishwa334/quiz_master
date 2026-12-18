package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;

public record SiteHistoryView(int version, JsonNode content, Instant publishedAt, String publishedBy) {
}
