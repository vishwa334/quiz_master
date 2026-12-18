package com.project.quizmasterbackend.dto;

import com.project.quizmasterbackend.services.MembershipService.BulkItemResult;

import java.util.List;

/** One result per distinct id, in request order. errorCode: NOT_FOUND, INVALID_TRANSITION, LAST_ADMIN or SELF_ACTION. */
public record BulkMembersResponse(List<BulkItemResult> results, int okCount, int failedCount) {

    public static BulkMembersResponse of(List<BulkItemResult> results) {
        int ok = (int) results.stream().filter(BulkItemResult::ok).count();
        return new BulkMembersResponse(results, ok, results.size() - ok);
    }
}
