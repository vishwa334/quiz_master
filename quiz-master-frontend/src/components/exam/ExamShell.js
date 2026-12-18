import React, { useState } from "react";
import cx from "../ui/cx";

/**
 * The exam window layout: a sticky top bar (title, timer, progress), the question area, and the question palette
 * (a side panel on wide screens, a bottom sheet on phones opened by the "Questions" button).
 * `timer` and `palette` are nodes; `answered` / `total` drive the progress bar.
 */
const ExamShell = ({ title, timer, answered, total, palette, children, banner }) => {
  const [sheet, setSheet] = useState(false);
  const pct = total > 0 ? Math.round((answered / total) * 100) : 0;
  return (
    <div className="min-h-screen bg-gradient-to-b from-indigo-50/70 to-qm-bg">
      <header className="sticky top-0 z-30 border-b border-qm-border bg-qm-surface/95 shadow-qm-sm backdrop-blur">
        <div className="mx-auto flex max-w-6xl flex-wrap items-center justify-between gap-x-qm-4 gap-y-qm-2 px-qm-4 py-qm-3">
          <div className="min-w-0">
            <p className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">Quiz</p>
            <h1 className="truncate font-heading text-lg font-bold text-qm-text sm:text-xl">{title}</h1>
          </div>
          {timer}
        </div>
        <div className="mx-auto max-w-6xl px-qm-4 pb-qm-3">
          <div className="mb-1 flex items-center justify-between text-sm">
            <span className="font-semibold text-qm-text" aria-live="polite">{answered} of {total} answered</span>
            <span className="text-qm-muted-text">{pct}%</span>
          </div>
          <div role="progressbar" aria-label="Answered questions" aria-valuemin={0} aria-valuemax={total} aria-valuenow={answered} className="h-2 w-full overflow-hidden rounded-full bg-slate-200">
            <div className="h-2 rounded-full bg-gradient-to-r from-qm-primary-600 to-qm-accent transition-all duration-500" style={{ width: `${pct}%` }} />
          </div>
        </div>
      </header>

      {banner}
      <div className="mx-auto grid max-w-6xl gap-qm-6 px-qm-4 py-qm-6 pb-28 lg:grid-cols-[minmax(0,1fr)_20rem] lg:pb-qm-6">
        <main id="qm-main" className="min-w-0 scroll-mt-32">{children}</main>

        {sheet && <button type="button" aria-label="Close question palette" className="fixed inset-0 z-30 bg-slate-900/40 lg:hidden" onClick={() => setSheet(false)} />}
        <aside
          aria-label="Question palette"
          className={cx(
            "fixed inset-x-0 bottom-0 z-40 max-h-[75vh] overflow-y-auto rounded-t-2xl border border-qm-border bg-qm-surface p-qm-4 shadow-qm-md transition-transform duration-300",
            "lg:static lg:max-h-none lg:translate-y-0 lg:self-start lg:rounded-qm lg:shadow-qm-sm lg:sticky lg:top-36",
            // max-lg: because Bootstrap's own .invisible / .visible are !important and would otherwise hide the panel on desktop too
            sheet ? "translate-y-0" : "max-lg:invisible max-lg:translate-y-full"
          )}
        >
          <div className="mb-qm-2 flex justify-end lg:hidden">
            <button type="button" className="rounded-qm px-3 py-1 text-sm font-semibold hover:bg-slate-100" onClick={() => setSheet(false)}>Close</button>
          </div>
          {typeof palette === "function" ? palette({ closeSheet: () => setSheet(false) }) : palette}
        </aside>

        <div className="fixed inset-x-0 bottom-0 z-20 border-t border-qm-border bg-qm-surface/95 p-qm-3 backdrop-blur lg:hidden">
          <button
            type="button"
            aria-expanded={sheet}
            onClick={() => setSheet(true)}
            className="flex w-full items-center justify-center gap-2 rounded-qm bg-qm-primary px-4 py-3 font-heading font-bold text-white shadow-qm-sm"
          >
            <svg aria-hidden="true" viewBox="0 0 20 20" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round"><path d="M3.5 5.5h3m3 0h7m-13 4.5h3m3 0h7m-13 4.5h3m3 0h7" /></svg>
            Questions ({answered}/{total})
          </button>
        </div>
      </div>
    </div>
  );
};
export default ExamShell;
