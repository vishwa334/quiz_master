package com.project.quizmasterbackend.dto;

import java.util.List;

/** What "publish results" did: how many attempts were published and which ones were left out (reason: NOT_FOUND, NOT_EVALUATED, ALREADY_PUBLISHED). */
public record PublishResultsView(int published, List<Skipped> skipped) {

    public record Skipped(Long attemptId, String reason) {
    }
}
