// One place that reads/writes the login session in localStorage.
// "user" and "jwtToken" keep their existing format (JSON strings) so existing pages keep working.
export const SESSION_EVENT = "qm-session-changed";

const read = (key) => {
  try {
    const v = localStorage.getItem(key);
    return v === null ? null : JSON.parse(v);
  } catch (e) {
    return null;
  }
};

export const getToken = () => read("jwtToken");
export const getUser = () => read("user");
export const getMemberships = () => read("memberships") || [];
export const getActiveOrganisationId = () => read("activeOrganisationId");
export const getMustChangePassword = () => read("mustChangePassword") === true;
/** Soft email verification: only an explicit false shows the banner (an older stored session is never nagged). */
export const getEmailVerified = () => read("emailVerified") !== false;
export const isLoggedIn = () => !!(getToken() && getUser());
export const authHeader = () => ({ headers: { Authorization: `Bearer ${getToken()}` } });

const notify = () => window.dispatchEvent(new Event(SESSION_EVENT));

export const saveSession = (data) => {
  localStorage.setItem("user", JSON.stringify(data.user));
  localStorage.setItem("jwtToken", JSON.stringify(data.jwtToken));
  localStorage.setItem("memberships", JSON.stringify(data.memberships || []));
  localStorage.setItem("activeOrganisationId", JSON.stringify(data.activeOrganisationId === undefined ? null : data.activeOrganisationId));
  localStorage.setItem("mustChangePassword", JSON.stringify(data.mustChangePassword === true));
  localStorage.setItem("emailVerified", JSON.stringify(data.emailVerified !== false));
  notify();
};

/** Merge parts of the session (after GET /api/me, org switch, password change). */
export const updateSession = (parts) => {
  if (parts.user !== undefined) localStorage.setItem("user", JSON.stringify(parts.user));
  if (parts.jwtToken !== undefined) localStorage.setItem("jwtToken", JSON.stringify(parts.jwtToken));
  if (parts.memberships !== undefined) localStorage.setItem("memberships", JSON.stringify(parts.memberships || []));
  if (parts.activeOrganisationId !== undefined) localStorage.setItem("activeOrganisationId", JSON.stringify(parts.activeOrganisationId));
  if (parts.mustChangePassword !== undefined) localStorage.setItem("mustChangePassword", JSON.stringify(parts.mustChangePassword === true));
  if (parts.emailVerified !== undefined) localStorage.setItem("emailVerified", JSON.stringify(parts.emailVerified !== false));
  notify();
};

export const clearSession = () => {
  localStorage.clear();
  notify();
};

export const isPlatformAdmin = (user) => !!(user && (user.roles || []).some((r) => r.roleName === "ADMIN"));

/** Memberships that can be switched to: ACTIVE membership in an ACTIVE organisation, one entry per organisation. */
export const switchableMemberships = (memberships) => {
  const seen = new Set();
  return (memberships || []).filter((m) => {
    if (m.status !== "ACTIVE" || (m.organisationStatus && m.organisationStatus !== "ACTIVE")) return false;
    if (seen.has(m.organisationId)) return false;
    seen.add(m.organisationId);
    return true;
  });
};

/** Workspace types: a college or an individual creator's own workspace (membership.organisationType). */
export const isCreatorWorkspace = (m) => !!m && m.organisationType === "INDIVIDUAL";
export const workspaceTypeLabel = (m) => (isCreatorWorkspace(m) ? "Creator" : "College");

export const ROLE_LABELS = {
  PLATFORM_ADMIN: "Platform admin",
  COLLEGE_ADMIN: "College admin",
  TEACHER: "Teacher",
  STUDENT: "Student",
  CREATOR: "Creator",
  PARTICIPANT: "Participant",
};

/** The role key shown in the UI: platform admin, else role in the active organisation, else participant. */
export const currentRoleKey = (user, memberships, activeOrganisationId) => {
  if (isPlatformAdmin(user)) return "PLATFORM_ADMIN";
  const active = (memberships || []).find((m) => m.organisationId === activeOrganisationId && m.status === "ACTIVE");
  return active ? active.role : "PARTICIPANT";
};

/** Every role key the person has right now (for route guards): ADMIN/USER plus the active organisation role. */
export const roleKeys = (user, memberships, activeOrganisationId) => {
  const keys = new Set((user && user.roles ? user.roles : []).map((r) => r.roleName));
  const k = currentRoleKey(user, memberships, activeOrganisationId);
  if (k !== "PLATFORM_ADMIN" && k !== "PARTICIPANT") keys.add(k);
  return keys;
};

/** Where "My dashboard" goes for a role key. */
export const DASHBOARD_BY_ROLE = {
  PLATFORM_ADMIN: "/admin/dashboard",
  COLLEGE_ADMIN: "/college/dashboard",
  TEACHER: "/teacher/students",
  STUDENT: "/student/dashboard",
  CREATOR: "/creator/dashboard",
  PARTICIPANT: "/profile",
};

/** Own dashboard of the person; `roleKey` defaults to the role in the stored session. */
export const dashboardPath = (user, roleKey) => {
  const key = roleKey || currentRoleKey(user, getMemberships(), getActiveOrganisationId());
  return DASHBOARD_BY_ROLE[key] || "/profile";
};

export const fullName = (user) => (user ? [user.firstName, user.lastName].filter(Boolean).join(" ") || user.username || "" : "");

export const initials = (user) => {
  const a = (user && user.firstName ? user.firstName.trim()[0] : "") || "";
  const b = (user && user.lastName ? user.lastName.trim()[0] : "") || "";
  return (a + b || (user && user.username ? user.username[0] : "?")).toUpperCase();
};

/** The person's own creator workspace (ACTIVE membership of type INDIVIDUAL), or null. */
export const creatorWorkspace = (memberships) =>
  switchableMemberships(memberships).find((m) => m.organisationType === "INDIVIDUAL" && m.role === "CREATOR") || null;
