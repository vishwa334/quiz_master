// Quiz state machine (PHASE6_SPEC section 2). The backend enforces it (409 INVALID_TRANSITION); screens only offer the moves allowed.
// DRAFT -> PUBLISHED (publish) -> ARCHIVED; PUBLISHED -> DRAFT (unpublish, only while nobody attempted it); ARCHIVED -> DRAFT (restore).
// Duplicate is available in every state.

export const QUIZ_TRANSITIONS = {
  DRAFT: ["publish", "archive"],
  PUBLISHED: ["unpublish", "archive"],
  ARCHIVED: ["restore"],
};
export const ACTION_LABEL = { edit: "Edit", publish: "Publish", unpublish: "Unpublish", archive: "Archive", restore: "Restore", duplicate: "Duplicate" };

/** Action keys offered on this quiz: "edit" always (opens it; read-only when the person cannot change it), the allowed moves and duplicate only when editable. */
export const quizActions = (quiz) => {
  if (!quiz) return [];
  return quiz.editable ? ["edit", ...(QUIZ_TRANSITIONS[quiz.status] || []), "duplicate"] : ["edit"];
};

export const STATUS_OPTIONS = ["DRAFT", "PUBLISHED", "ARCHIVED"];

export const VISIBILITY_LABEL = {
  PUBLIC: "Public (anyone)",
  PLATFORM_MEMBERS: "All signed-in members",
  ORGANISATION: "My college only (assigned students)",
  PRIVATE: "Private (staff only)",
};

/** Workspace kind of the signed-in staff member, from the role key. */
export const workspaceKind = (roleKey) => (roleKey === "PLATFORM_ADMIN" ? "PLATFORM" : roleKey === "CREATOR" ? "CREATOR" : "COLLEGE");
export const allowedVisibility = (kind) =>
  kind === "PLATFORM" ? ["PLATFORM_MEMBERS", "PUBLIC", "PRIVATE"] : kind === "CREATOR" ? ["PRIVATE", "PUBLIC"] : ["ORGANISATION", "PUBLIC", "PRIVATE"];
export const mayCharge = (kind) => kind !== "COLLEGE";
/** Assign tab: college quizzes of ORGANISATION visibility only. */
export const canAssign = (kind, quiz) => kind === "COLLEGE" && !!quiz && quiz.visibility === "ORGANISATION";

export const ERROR_TEXT = {
  INVALID_TRANSITION: "That move is not allowed from the quiz's current state.",
  QUIZ_HAS_ATTEMPTS: "Students have already attempted this quiz, so it cannot go back to draft. Archive it instead.",
  QUIZ_NOT_ASSIGNABLE: "Only college quizzes shared with the college can be assigned.",
  QUIZ_PUBLISHED: "Unpublish this quiz first, then edit its questions.",
  QUESTION_IN_PUBLISHED_QUIZ: "This question is in a published quiz. Duplicate it to edit a copy, or unpublish the quiz first.",
  STALE_QUIZ: "Someone else changed this quiz. Reload the page and try again.",
  PAYOUT_ACCOUNT_REQUIRED: "Connect your payout account before you publish a paid quiz. Open Earnings to connect payouts.",
};
/** Friendly message for an API failure (`error.api`). */
export const apiMessage = (api, fallback = "That did not work. Please try again.") => (api && (ERROR_TEXT[api.code] || api.message)) || fallback;

// ---- dates: the form works in local "YYYY-MM-DDTHH:mm"; the API wants an ISO instant.
const pad = (n) => String(n).padStart(2, "0");
export const toLocalInput = (iso) => {
  if (!iso) return "";
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return "";
  return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
};
export const fromLocalInput = (v) => {
  if (!v) return null;
  const d = new Date(v);
  return Number.isNaN(d.getTime()) ? null : d.toISOString();
};
