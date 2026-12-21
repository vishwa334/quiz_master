import React from "react";
import Button from "../ui/Button";
import ResultState, { scoreText } from "./ResultState";
import { plural } from "../../lib/plural";

const Stat = ({ label, value }) => (
  <div className="rounded-qm border border-qm-border bg-qm-bg p-qm-3 text-center">
    <dt className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">{label}</dt>
    <dd className="mt-1 font-heading text-2xl font-bold tabular-nums text-qm-text">{value}</dd>
  </div>
);

/** What the student sees right after submitting (and when an attempt was already closed): the score only when it is published. */
const ExamResultPanel = ({ attempt }) => {
  const published = attempt.resultState === "PUBLISHED" && attempt.result;
  const r = attempt.result;
  return (
    <div className="flex min-h-screen items-center justify-center bg-gradient-to-b from-indigo-50/70 to-qm-bg p-qm-4">
      <section aria-labelledby="result-title" className="w-full max-w-lg rounded-qm border border-qm-border bg-qm-surface p-qm-8 text-center shadow-qm-md">
        <div aria-hidden="true" className="mx-auto mb-qm-4 flex h-14 w-14 items-center justify-center rounded-full bg-green-100 text-green-700">
          <svg viewBox="0 0 20 20" className="h-8 w-8" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round"><path d="m4.5 10.5 3.5 3.5 7.5-8" /></svg>
        </div>
        <h1 id="result-title" className="font-heading text-2xl font-bold text-qm-text">Quiz submitted</h1>
        <p className="mt-1 text-qm-muted-text">{attempt.quizTitle}</p>
        {published ? (
          <div role="status" className="mt-qm-6">
            <p className="font-heading text-4xl font-bold tabular-nums text-qm-primary" data-testid="final-score">{scoreText(r)}</p>
            <div className="mt-2"><ResultState attempt={attempt} /></div>
            <dl className="mt-qm-4 grid grid-cols-2 gap-qm-3 sm:grid-cols-4" aria-label="Result summary">
              {r.correct != null && <Stat label="Correct" value={r.correct} />}
              {r.incorrect != null && <Stat label="Wrong" value={r.incorrect} />}
              {r.attempted != null && <Stat label="Answered" value={r.attempted} />}
              {r.unattempted != null && <Stat label="Skipped" value={r.unattempted} />}
            </dl>
            {r.timeTakenSeconds != null && <p className="mt-qm-3 text-sm text-qm-muted-text">Time taken: {plural(Math.max(1, Math.round(r.timeTakenSeconds / 60)), "minute")}</p>}
          </div>
        ) : (
          <div role="status" className="mt-qm-6">
            <ResultState attempt={attempt} />
            <p className="mt-qm-3 text-qm-muted-text">
              {attempt.resultState === "RESULTS_HELD"
                ? "Your answers are saved. The teacher will publish the results; you will see your score in My results."
                : "Your answers are saved. Some answers are marked by hand, so your score appears in My results once your teacher publishes it."}
            </p>
          </div>
        )}
        <div className="mt-qm-6 flex flex-wrap justify-center gap-qm-3">
          <Button to="/quizResults">My results</Button>
          <Button variant="secondary" to="/my-exams">My exams</Button>
        </div>
      </section>
    </div>
  );
};
export default ExamResultPanel;
