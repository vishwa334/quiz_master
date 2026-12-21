package com.project.quizmasterbackend.services;

import com.project.quizmasterbackend.exceptions.ConflictException;
import com.project.quizmasterbackend.models.Membership;
import com.project.quizmasterbackend.models.MembershipRole;
import com.project.quizmasterbackend.models.MembershipStatus;

/** Guard rails around membership changes (on top of the state machine in MembershipStatus). */
public final class MembershipRules {

    private MembershipRules() {
    }

    /**
     * A college admin cannot suspend or reject their own membership, and the last ACTIVE college admin of an
     * organisation cannot be suspended or removed (nor can anyone remove themselves). Both are 409.
     *
     * @param activeCollegeAdmins number of ACTIVE COLLEGE_ADMIN memberships in the organisation
     */
    public static void requireAllowed(Membership target, MembershipStatus next, long actorUserId, long activeCollegeAdmins) {
        if (next != MembershipStatus.SUSPENDED && next != MembershipStatus.REJECTED && next != MembershipStatus.REMOVED) return;
        boolean lastAdmin = (next == MembershipStatus.SUSPENDED || next == MembershipStatus.REMOVED)
                && target.getRole() == MembershipRole.COLLEGE_ADMIN
                && target.getStatus() == MembershipStatus.ACTIVE
                && activeCollegeAdmins <= 1;
        if (lastAdmin) {
            throw new ConflictException("The last active college admin cannot be " + (next == MembershipStatus.REMOVED ? "removed" : "suspended"), "LAST_ADMIN");
        }
        if (target.getUser().getUserId() == actorUserId) {
            throw new ConflictException("You cannot " + (next == MembershipStatus.SUSPENDED ? "suspend" : next == MembershipStatus.REMOVED ? "remove" : "reject") + " your own membership", "SELF_ACTION");
        }
    }
}
