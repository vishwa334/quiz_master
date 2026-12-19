import React from "react";
import Badge from "../ui/Badge";
import { EVENT_LABEL } from "../../lib/attemptRules";
import { fmtDate } from "../../lib/format";

const pad = (n) => String(n).padStart(2, "0");
const time = (iso) => {
  const d = new Date(iso);
  return Number.isNaN(d.getTime()) ? "-" : `${fmtDate(iso)} ${pad(d.getHours())}:${pad(d.getMinutes())}:${pad(d.getSeconds())}`;
};
const QUIET = new Set(["TAB_VISIBLE", "FULLSCREEN_ENTER", "RESUMED"]);

/** What the exam window reported about the student's behaviour: a count per kind, then the timeline (oldest first). */
const IntegrityTimeline = ({ summary = {}, events = [], total = 0 }) => {
  const kinds = Object.entries(summary).filter(([, n]) => n > 0);
  return (
    <section aria-labelledby="integrity-title" className="rounded-qm border border-qm-border bg-qm-surface p-qm-4 shadow-qm-sm">
      <h2 id="integrity-title" className="font-heading text-lg font-bold text-qm-text">Integrity timeline</h2>
      {events.length === 0 ? (
        <p className="mt-2 text-qm-muted-text">Nothing unusual was recorded.</p>
      ) : (
        <>
          <div className="mt-2 flex flex-wrap gap-1.5" aria-label="Event counts">
            {kinds.map(([type, n]) => <Badge key={type} tone={QUIET.has(type) ? "neutral" : "warning"}>{EVENT_LABEL[type] || type}: {n}</Badge>)}
          </div>
          <ol className="mt-qm-3 max-h-80 space-y-1 overflow-y-auto text-sm">
            {events.map((e, i) => (
              <li key={`${e.occurredAt}-${i}`} className="flex gap-3 border-b border-qm-border py-1 last:border-0">
                <time dateTime={e.occurredAt} className="shrink-0 tabular-nums text-qm-muted-text">{time(e.occurredAt)}</time>
                <span className={QUIET.has(e.type) ? "text-qm-text" : "font-semibold text-amber-900"}>{EVENT_LABEL[e.type] || e.type}{e.details ? ` (${e.details})` : ""}</span>
              </li>
            ))}
          </ol>
          {total > events.length && <p className="mt-2 text-xs text-qm-muted-text">Showing the first {events.length} of {total} events.</p>}
        </>
      )}
    </section>
  );
};
export default IntegrityTimeline;
