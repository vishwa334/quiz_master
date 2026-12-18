import { useEffect, useState } from "react";

/** The current time as a number of ms, refreshed every `ms` (one shared clock per page for countdowns). */
export default function useNow(ms = 1000) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), ms);
    return () => clearInterval(id);
  }, [ms]);
  return now;
}

/** "2 days 3 hours", "3 hours 10 minutes", "4 minutes 05 seconds", "12 seconds" from a number of milliseconds. */
export const countdownText = (ms) => {
  const s = Math.max(0, Math.floor(ms / 1000));
  const d = Math.floor(s / 86400);
  const h = Math.floor((s % 86400) / 3600);
  const m = Math.floor((s % 3600) / 60);
  const sec = s % 60;
  const unit = (n, w) => `${n} ${w}${n === 1 ? "" : "s"}`;
  if (d > 0) return `${unit(d, "day")} ${unit(h, "hour")}`;
  if (h > 0) return `${unit(h, "hour")} ${unit(m, "minute")}`;
  if (m > 0) return `${unit(m, "minute")} ${String(sec).padStart(2, "0")} seconds`;
  return unit(sec, "second");
};
