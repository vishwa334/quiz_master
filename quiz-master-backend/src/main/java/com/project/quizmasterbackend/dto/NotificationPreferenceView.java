package com.project.quizmasterbackend.dto;

/**
 * One notification the person can see in their settings. locked = true for the emails that are always sent (reset, verification,
 * invite, result, certificate, security): they show as on and cannot be switched off; reason says why.
 */
public record NotificationPreferenceView(String category, String label, String description, boolean enabled, boolean locked, String reason) {
}
