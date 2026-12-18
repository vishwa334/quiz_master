/** Dates are always YYYY-MM-DD. Accepts an ISO timestamp or date string; empty -> "-". */
export const fmtDate = (value) => (value ? String(value).slice(0, 10) : "-");

/** YYYY-MM-DD HH:MM (UTC as sent by the server). */
export const fmtDateTime = (value) => (value ? `${String(value).slice(0, 10)} ${String(value).slice(11, 16)}` : "-");
