// Allowed transitions of the Phase 3 state machines (PHASE3_SPEC section 3). The backend enforces them (409 on illegal moves);
// the screens only offer the moves that are allowed.

/** College: APPLIED -> ACTIVE (approve) / REJECTED (reject); ACTIVE <-> SUSPENDED. Only the platform admin moves it. */
export const COLLEGE_ACTIONS = {
  APPLIED: ["approve", "reject"],
  ACTIVE: ["suspend"],
  SUSPENDED: ["reactivate"],
  REJECTED: [],
};
export const collegeActions = (status) => COLLEGE_ACTIONS[status] || [];

/** Membership: PENDING -> ACTIVE / REJECTED; ACTIVE <-> SUSPENDED; PENDING / ACTIVE / SUSPENDED -> REMOVED (see canRemoveMember). Moved by the college admin of that college. */
export const MEMBER_ACTIONS = {
  PENDING: ["approve", "reject"],
  ACTIVE: ["suspend"],
  SUSPENDED: ["reactivate"],
  REJECTED: [],
};
/** A college admin cannot suspend or reject their own membership. */
export const memberActions = (member, currentUserId) => {
  const all = MEMBER_ACTIONS[member.status] || [];
  if (member.userId === currentUserId) return all.filter((a) => a !== "suspend" && a !== "reject");
  return all;
};

/**
 * REMOVED is terminal: PENDING, ACTIVE and SUSPENDED can be removed from the college by the college admin (never one's own
 * membership). The only way back is adding the person again (a new "Add person"). A removed member cannot be edited.
 */
export const REMOVABLE_STATUSES = ["PENDING", "ACTIVE", "SUSPENDED"];
export const canRemoveMember = (member, currentUserId) => REMOVABLE_STATUSES.includes(member.status) && member.userId !== currentUserId;
export const canEditMember = (member) => member.status !== "REMOVED";

export const ACTION_LABELS = {
  approve: "Approve", reject: "Reject", suspend: "Suspend", reactivate: "Reactivate", remove: "Remove from college",
};

/** Creator workspace (platform admin only): ACTIVE <-> SUSPENDED. */
export const CREATOR_ACTIONS = {
  ACTIVE: ["suspend"],
  SUSPENDED: ["reactivate"],
};
export const creatorActions = (status) => CREATOR_ACTIONS[status] || [];
