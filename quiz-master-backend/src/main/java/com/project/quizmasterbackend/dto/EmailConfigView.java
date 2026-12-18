package com.project.quizmasterbackend.dto;

import java.util.List;

/** Read-only email settings for the admin screen. Never contains keys, passwords or tokens. */
public record EmailConfigView(String activeProvider, String backupProvider, String fromAddress, String fromName,
                              String pollInterval, int batchSize, int maxAttempts, boolean schedulerEnabled,
                              List<ProviderUsage> providers) {

    /** dailyLimit 0 = unlimited; sentToday counts successful sends since 00:00 UTC. */
    public record ProviderUsage(String name, String role, int dailyLimit, long sentToday) {
    }
}
