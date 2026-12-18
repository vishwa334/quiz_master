const pad = (n) => String(n).padStart(2, "0");
const toLocal = (value) => {
  if (!value) return null;
  const s = String(value);
  if (/^\d{4}-\d{2}-\d{2}$/.test(s)) return null; // plain date: no time zone to convert
  const d = new Date(s);
  return Number.isNaN(d.getTime()) ? null : d;
};
const ymd = (d) => `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}`;

/** Dates are always YYYY-MM-DD in the viewer's local time. Accepts an ISO timestamp or date string; empty -> "-". */
export const fmtDate = (value) => {
  if (!value) return "-";
  const d = toLocal(value);
  return d ? ymd(d) : String(value).slice(0, 10);
};

/** YYYY-MM-DD HH:MM in the viewer's local time (server sends UTC instants). */
export const fmtDateTime = (value) => {
  if (!value) return "-";
  const d = toLocal(value);
  return d ? `${ymd(d)} ${pad(d.getHours())}:${pad(d.getMinutes())}` : String(value).slice(0, 10);
};
