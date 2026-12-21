package com.project.quizmasterbackend.dto;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/** What the public site reads: published content only, keyed by section. Never contains drafts. */
public record PublicSitePage(String page, Map<String, JsonNode> sections) {
}
