import React, { useEffect, useRef, useState } from "react";
import cx from "../ui/cx";

const pad = (n) => String(n).padStart(2, "0");
export const formatClock = (s) => {
  const t = Math.max(0, Math.floor(s));
  const h = Math.floor(t / 3600);
  const m = Math.floor((t % 3600) / 60);
  return `${h > 0 ? `${h}:${pad(m)}` : pad(m)}:${pad(t % 60)}`;
};
/** "normal" | "warn" (< 5 min, amber) | "danger" (< 1 min, red). */
export const timerTone = (s) => (s < 60 ? "danger" : s < 300 ? "warn" : "normal");

const TONE = {
  normal: "bg-indigo-50 text-qm-primary ring-indigo-200",
  warn: "bg-amber-100 text-amber-900 ring-amber-300",
  danger: "bg-red-100 text-red-800 ring-red-300 animate-pulse",
};

/** The remaining time as a clock that turns amber under 5 minutes and red under 1. Screen readers hear the two thresholds, not every second. */
const ExamTimer = ({ seconds }) => {
  const tone = timerTone(seconds);
  const [announce, setAnnounce] = useState("");
  const last = useRef("normal");
  useEffect(() => {
    if (tone !== last.current) {
      last.current = tone;
      if (tone === "warn") setAnnounce("Less than 5 minutes left");
      if (tone === "danger") setAnnounce("Less than 1 minute left");
    }
  }, [tone]);
  return (
    <div className="flex items-center gap-2">
      <div
        role="timer"
        aria-label={`Time remaining ${formatClock(seconds)}`}
        data-tone={tone}
        className={cx("inline-flex items-center gap-2 rounded-full px-4 py-1.5 font-heading text-lg font-bold tabular-nums ring-1 transition-colors duration-300", TONE[tone])}
      >
        <svg aria-hidden="true" viewBox="0 0 20 20" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round"><path d="M10 5v5l3 2M10 17a7 7 0 1 0 0-14 7 7 0 0 0 0 14Z" /></svg>
        {formatClock(seconds)}
      </div>
      <span className="sr-only" role="status" aria-live="polite">{announce}</span>
    </div>
  );
};
export default ExamTimer;
