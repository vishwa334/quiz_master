import React from "react";
import Button from "../ui/Button";
import QuestionPalette from "./QuestionPalette";
import { PALETTE, PALETTE_ORDER, paletteCounts } from "../../lib/examPalette";

const TONE = {
  ANSWERED: "border-green-300 bg-green-50 text-green-900",
  OPENED: "border-amber-300 bg-amber-50 text-amber-900",
  SKIPPED: "border-red-300 bg-red-50 text-red-900",
  MARKED: "border-purple-300 bg-purple-50 text-purple-900",
  UNVISITED: "border-slate-300 bg-slate-50 text-slate-800",
};

/** Before submitting: counts per state, the palette (jump back to any question), "Go back" or "Submit". Unanswered questions show red here. */
const ExamReview = ({ state, onJump, onBack, onSubmit, submitting = false, error }) => {
  const counts = paletteCounts(state, { review: true });
  const unanswered = counts.total - counts.answeredTotal;
  return (
    <section aria-labelledby="review-title" className="rounded-qm border border-qm-border bg-qm-surface p-qm-6 shadow-qm-sm">
      <h2 id="review-title" className="font-heading text-2xl font-bold">Review your answers</h2>
      <p className="mt-1 text-qm-muted-text">
        {unanswered === 0 ? "You answered every question. Submit when you are ready." : `${unanswered} ${unanswered === 1 ? "question is" : "questions are"} still unanswered. You can go back and answer ${unanswered === 1 ? "it" : "them"}.`}
      </p>
      <dl className="mt-qm-4 grid grid-cols-2 gap-qm-3 sm:grid-cols-3 lg:grid-cols-5" aria-label="Answer summary">
        {PALETTE_ORDER.map((key) => (
          <div key={key} className={`rounded-qm border p-qm-3 ${TONE[key]}`}>
            <dt className="text-xs font-semibold uppercase tracking-wide">{PALETTE[key].label}</dt>
            <dd className="mt-1 font-heading text-3xl font-bold tabular-nums" data-testid={`review-${key}`}>{counts[key]}</dd>
          </div>
        ))}
      </dl>
      {counts.markedAnswered > 0 && <p className="mt-qm-2 text-sm text-qm-muted-text">{counts.markedAnswered} of the questions marked for review {counts.markedAnswered === 1 ? "is" : "are"} also answered.</p>}
      <div className="mt-qm-6"><QuestionPalette state={state} review onJump={onJump} showLegend={false} /></div>
      {error && <p role="alert" className="mt-qm-4 font-semibold text-qm-danger">{error}</p>}
      <div className="mt-qm-6 flex flex-wrap justify-end gap-qm-3">
        <Button variant="secondary" size="lg" onClick={onBack} disabled={submitting}>Go back</Button>
        <Button size="lg" onClick={onSubmit} loading={submitting}>Submit quiz</Button>
      </div>
    </section>
  );
};
export default ExamReview;
