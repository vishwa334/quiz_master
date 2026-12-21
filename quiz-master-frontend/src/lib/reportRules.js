import { fmtDate, fmtDateTime } from "./format";

/** Filters in the order they are shown; the catalog says which of them a report uses for the signed-in role. */
export const FILTER_ORDER = ["from", "to", "organisationId", "departmentId", "teacherId", "quizId", "categoryId", "studentId", "status", "gateway"];
export const FILTER_LABELS = {
  from: "From date", to: "To date", organisationId: "College", departmentId: "Department", teacherId: "Teacher", quizId: "Quiz",
  categoryId: "Subject", studentId: "Student", status: "Status", gateway: "Payment gateway",
};
/** Filters picked from a searchable list: the lookup kind, the letters needed before searching, and whether a college narrows it. */
export const PICKERS = {
  organisationId: { kind: "organisations", minChars: 0, narrow: false, placeholder: "Search colleges" },
  departmentId: { kind: "departments", minChars: 0, narrow: true, placeholder: "Search departments" },
  teacherId: { kind: "teachers", minChars: 2, narrow: true, placeholder: "Type a teacher's name" },
  quizId: { kind: "quizzes", minChars: 0, narrow: true, placeholder: "Search quizzes" },
  studentId: { kind: "students", minChars: 2, narrow: true, placeholder: "Type a student's name" },
};
/** Picking another college clears the filters that were narrowed by the old one. */
export const DEPENDENT_FILTERS = ["departmentId", "teacherId", "quizId", "studentId"];
/** Roles without a college cannot list departments or teachers (the server answers 403), so those pickers are hidden. */
export const NO_STAFF_LOOKUP_ROLES = ["STUDENT", "CREATOR", "PARTICIPANT"];

/** Filters from a URL query string: only the known filter names, plus the saved pick labels ("l.<name>"). */
export const filtersFromQuery = (params, allowed = FILTER_ORDER) => {
  const values = {};
  const labels = {};
  allowed.forEach((name) => {
    const v = params.get(name);
    if (v) values[name] = v;
    const l = params.get(`l.${name}`);
    if (v && l) labels[name] = l;
  });
  return { values, labels };
};

export const GATEWAYS = [{ value: "STRIPE", label: "Stripe" }, { value: "DEMO", label: "Demo" }];
export const FORMATS = [
  { id: "csv", label: "CSV", ext: "csv" },
  { id: "xlsx", label: "Excel", ext: "xlsx" },
  { id: "pdf", label: "PDF", ext: "pdf" },
];

const money = (v) => `\u20B9${Number(v).toLocaleString("en-IN", { minimumFractionDigits: 2, maximumFractionDigits: 2 })}`;

/** One report cell as text, by the type the server declares for the column. Dates are always YYYY-MM-DD. */
export const formatCell = (value, type) => {
  if (value === null || value === undefined || value === "") return "-";
  switch (type) {
    case "DATE": return fmtDate(value);
    case "DATETIME": return fmtDateTime(value);
    case "MONEY": return Number.isNaN(Number(value)) ? String(value) : money(value);
    case "PERCENT": return Number.isNaN(Number(value)) ? String(value) : `${Number(value).toFixed(1)}%`;
    case "DECIMAL": return Number.isNaN(Number(value)) ? String(value) : Number(value).toFixed(2);
    case "INT": return Number.isNaN(Number(value)) ? String(value) : Number(value).toLocaleString("en-IN");
    default: return String(value);
  }
};

/** A dashboard number card value by unit (COUNT, PERCENT, INR). */
export const formatMetric = (value, unit) => {
  if (value === null || value === undefined) return "-";
  if (unit === "INR") return money(value);
  if (unit === "PERCENT") return `${Number(value).toFixed(1)}%`;
  return typeof value === "number" ? value.toLocaleString("en-IN") : String(value);
};

/** Rows of a report page ({columns, rows: [[...]]}) as objects keyed by column, each with a unique `_row` for list keys. */
let rowSeq = 0;
export const rowsToItems = (columns, rows) =>
  (rows || []).map((r) => {
    const o = { _row: ++rowSeq };
    columns.forEach((c, i) => { o[c.key] = r[i]; });
    return o;
  });

/** Only the filters that have a value (these are the query string of the report and of its export). */
export const activeFilters = (filters) => {
  const out = {};
  Object.entries(filters || {}).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== "") out[k] = v; });
  return out;
};

const CODE_MESSAGES = {
  FILTER_NOT_ALLOWED: "One of the filters is not available for your role. Remove it and try again.",
  REPORT_NOT_ALLOWED: "Your role cannot open this report.",
  DASHBOARD_NOT_ALLOWED: "Your role cannot open this dashboard.",
  RATE_LIMITED: "You are refreshing too quickly. Wait a minute and try again.",
  EXPORT_NOT_READY: "This export is still being prepared. Try again in a moment.",
  EXPORT_FAILED: "This export could not be prepared. Request it again from the report.",
  EXPORT_EXPIRED: "This export has expired. Request it again from the report.",
  CANNOT_REMOVE_OWN_ADMIN: "You cannot remove your own administrator role. Ask another administrator to do it.",
  LAST_ADMIN: "This is the last active administrator. Make someone else an administrator first.",
  NO_CHANGE: "This account already has exactly these roles.",
};

/** A plain message for an API error: the known codes first, then the server's own sentence. */
export const apiMessage = (error, fallback = "Something went wrong. Please try again.") => {
  const api = error && error.api;
  if (!api) return fallback;
  return CODE_MESSAGES[api.code] || api.message || fallback;
};

/** Platform role choices of the editor. USER is always kept by the server. */
export const hasAdminRole = (user) => (user && user.roles ? user.roles : []).includes("ADMIN");

/** PT24H <-> "24h" for the reminder offsets on the platform settings screen. */
export const offsetsToText = (list) =>
  (list || []).map((iso) => {
    const m = /^PT(\d+)([HM])$/i.exec(iso);
    return m ? `${m[1]}${m[2].toLowerCase()}` : iso;
  }).join(", ");
export const textToOffsets = (text) => {
  const parts = String(text || "").split(",").map((p) => p.trim()).filter(Boolean);
  const out = [];
  for (const p of parts) {
    const m = /^(\d+)\s*([hm]?)$/i.exec(p);
    if (m) out.push(`PT${m[1]}${(m[2] || "h").toUpperCase()}`);
    else if (/^P(T\d+[HM]|\d+D)$/i.test(p)) out.push(p.toUpperCase());
    else return null;
  }
  return out;
};

export const DASHBOARD_LABELS = { platform: "Platform", college: "College", teacher: "Teacher", creator: "Creator", student: "My results" };
export const EXPORT_STATUS_LABELS = { QUEUED: "Queued", RUNNING: "Being prepared", DONE: "Ready", FAILED: "Failed", EXPIRED: "Expired" };
export const EXTENSION_OF = { CSV: "csv", XLSX: "xlsx", PDF: "pdf" };
