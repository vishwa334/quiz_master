const hasControlOrBackslash = (v) => [...v].some((ch) => ch === "\\" || ch.charCodeAt(0) < 32);

/** A return address is only used when it stays on this site: a relative path starting with a single "/". */
export const safeReturnTo = (value) => {
  if (typeof value !== "string") return null;
  const v = value.trim();
  if (!v.startsWith("/") || v.startsWith("//") || v.startsWith("/\\") || hasControlOrBackslash(v)) return null;
  return v;
};

/** "?returnTo=%2Fquiz%2Fabc" for a safe path, otherwise "". */
export const returnToQuery = (value) => {
  const safe = safeReturnTo(value);
  return safe ? `?returnTo=${encodeURIComponent(safe)}` : "";
};

/** The safe return path in a query string ("?returnTo=..."), or null. */
export const readReturnTo = (search) => safeReturnTo(new URLSearchParams(search || "").get("returnTo"));
