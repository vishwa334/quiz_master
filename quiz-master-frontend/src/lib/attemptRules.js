// Staff-side rules for attempts (PHASE8_SPEC section 2): marking range, publish reasons, integrity labels. No React.

/** Error text for the marks typed for a written answer, or null when fine. Allowed: a number from 0 to the question's marks (2 decimals). */
export const validateMarks = (raw, max) => {
  const text = String(raw === undefined || raw === null ? "" : raw).trim();
  if (text === "") return "Enter the marks, from 0 to " + Number(max);
  if (!/^\d+(\.\d{1,2})?$/.test(text)) return "Use a number such as 3 or 2.5";
  const n = Number(text);
  if (n > Number(max)) return `Marks cannot be more than ${Number(max)}`;
  return null;
};
export const validateComment = (comment) => (String(comment || "").length > 2000 ? "The comment can be 2000 characters at most" : null);

export const EVENT_LABEL = {
  TAB_HIDDEN: "Switched to another tab",
  TAB_VISIBLE: "Came back to the tab",
  FULLSCREEN_EXIT: "Left full screen",
  FULLSCREEN_ENTER: "Entered full screen",
  COPY_BLOCKED: "Tried to copy",
  PASTE_BLOCKED: "Tried to paste",
  CUT_BLOCKED: "Tried to cut",
  CONTEXT_MENU_BLOCKED: "Tried the right-click menu",
  PRINT_SCREEN: "Pressed Print Screen",
  PRINT_BLOCKED: "Tried to print",
  LEAVE_PAGE: "Left or reloaded the page",
  RESUMED: "Resumed the exam",
  BLUR: "Window lost focus",
};
export const SKIP_LABEL = {
  NOT_FOUND: "not found",
  NOT_EVALUATED: "still has answers to mark",
  ALREADY_PUBLISHED: "already published",
};
export const SUBMIT_REASON_LABEL = { MANUAL: "Submitted by the student", TIME_UP: "Time ran out", AUTO_SERVER: "Closed by the server" };

/** "3 published. 1 skipped (still has answers to mark)." */
export const publishSummary = (res) => {
  const skipped = (res && res.skipped) || [];
  const base = `${res ? res.published : 0} ${res && res.published === 1 ? "result" : "results"} published.`;
  if (!skipped.length) return base;
  const reasons = [...new Set(skipped.map((s) => SKIP_LABEL[s.reason] || s.reason))].join(", ");
  return `${base} ${skipped.length} skipped (${reasons}).`;
};

export const ATTEMPT_STATUS_OPTIONS = ["IN_PROGRESS", "SUBMITTED", "EVALUATED", "PUBLISHED"];
