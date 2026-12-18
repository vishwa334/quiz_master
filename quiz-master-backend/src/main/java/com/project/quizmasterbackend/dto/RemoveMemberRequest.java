package com.project.quizmasterbackend.dto;

import jakarta.validation.constraints.Size;

/** Optional reason when a college admin removes a member from the college. */
public record RemoveMemberRequest(@Size(max = 500) String reason) {
}
