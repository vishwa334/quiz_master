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

/** Membership: PENDING -> ACTIVE / REJECTED; ACTIVE <-> SUSPENDED. Moved by the college admin of that college. */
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

export const ACTION_LABELS = {
  approve: "Approve", reject: "Reject", suspend: "Suspend", reactivate: "Reactivate",
};
