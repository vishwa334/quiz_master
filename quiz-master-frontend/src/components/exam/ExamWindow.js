import React, { useCallback, useEffect, useReducer, useRef, useState } from "react";
import Button from "../ui/Button";
import ExamShell from "./ExamShell";
import ExamTimer from "./ExamTimer";
import ExamReview from "./ExamReview";
import OptionButton from "./OptionButton";
import QuestionPalette, { PaletteLegend } from "./QuestionPalette";
import useCountdown from "./useCountdown";
import { answerSheet, examReducer, initialExam, isAnswered, paletteCounts } from "../../lib/examPalette";
import { plural } from "../../lib/plural";

const LETTERS = ["A", "B", "C", "D", "E", "F"];
const typingTarget = (el) => !!el && (el.tagName === "TEXTAREA" || el.tagName === "SELECT" || (el.tagName === "INPUT" && el.type !== "checkbox" && el.type !== "radio"));

/**
 * The exam window. State machines: palette (lib/examPalette reducer) and view QUESTION <-> REVIEW -> SUBMITTED.
 * `questions`: [{id, content, image, marks, options:[{value,text}]}]; `durationSeconds` starts the countdown.
 * `onSubmit(answerSheet)` returns a promise; it runs once on Submit, or when the time reaches 0 (a failed submit can be retried).
 * Keyboard: 1-4 answer, Up/Down move the answer, N / Right next, P / Left previous.
 */
const ExamWindow = ({ title, questions, durationSeconds, onSubmit }) => {
  const [state, dispatch] = useReducer(examReducer, questions.map((q) => q.id), initialExam);
  const [view, setView] = useState("QUESTION");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [done, setDone] = useState(false);
  const stateRef = useRef(state);
  stateRef.current = state;
  const busy = useRef(false);

  const submit = useCallback(async () => {
    if (busy.current || done) return;
    busy.current = true;
    setSubmitting(true);
    setError(null);
    try {
      await onSubmit(answerSheet(stateRef.current));
      setDone(true);
    } catch (e) {
      setError((e && e.api && e.api.message) || "The quiz could not be submitted. Check your connection and try again.");
      setView("REVIEW");
    } finally {
      busy.current = false;
      setSubmitting(false);
    }
  }, [onSubmit, done]);

  const seconds = useCountdown(durationSeconds, submit);

  useEffect(() => {
    if (done) return undefined;
    const warn = (e) => { e.preventDefault(); e.returnValue = ""; };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [done]);

  const q = questions[state.current];
  const last = state.current === questions.length - 1;

  const select = useCallback((value) => dispatch({ type: "ANSWER", value }), []);
  const next = useCallback(() => (last ? setView("REVIEW") : dispatch({ type: "NEXT" })), [last]);

  useEffect(() => {
    if (view !== "QUESTION" || done) return undefined;
    const onKey = (e) => {
      if (e.ctrlKey || e.metaKey || e.altKey || typingTarget(e.target)) return;
      const cur = questions[stateRef.current.current];
      if (!cur) return;
      if (/^[1-9]$/.test(e.key)) {
        const opt = cur.options[Number(e.key) - 1];
        if (opt) { e.preventDefault(); select(opt.value); }
      } else if (e.key === "ArrowDown" || e.key === "ArrowUp") {
        e.preventDefault();
        const idx = cur.options.findIndex((o) => o.value === stateRef.current.answers[cur.id]);
        const to = e.key === "ArrowDown" ? Math.min(cur.options.length - 1, idx + 1) : Math.max(0, idx < 0 ? 0 : idx - 1);
        if (cur.options[to]) select(cur.options[to].value);
      } else if (e.key === "n" || e.key === "N" || e.key === "ArrowRight") {
        e.preventDefault();
        if (stateRef.current.current < questions.length - 1) dispatch({ type: "NEXT" });
      } else if (e.key === "p" || e.key === "P" || e.key === "ArrowLeft") {
        e.preventDefault();
        dispatch({ type: "PREV" });
      }
    };
    document.addEventListener("keydown", onKey);
    return () => document.removeEventListener("keydown", onKey);
  }, [view, done, questions, select]);

  // Switching between the question and the review screen starts at the top of the content, never behind the sticky bar.
  useEffect(() => {
    const main = document.getElementById("qm-main");
    if (main && typeof main.scrollIntoView === "function") main.scrollIntoView({ block: "start" });
  }, [view]);

  const counts = paletteCounts(state);
  const jump = (i) => { dispatch({ type: "GO", index: i }); setView("QUESTION"); };

  if (done) {
    return (
      <div className="flex min-h-screen items-center justify-center bg-qm-bg p-qm-4">
        <div role="status" className="max-w-md rounded-qm border border-qm-border bg-qm-surface p-qm-8 text-center shadow-qm-md">
          <h1 className="font-heading text-2xl font-bold">Quiz submitted</h1>
          <p className="mt-2 text-qm-muted-text">Your answers were saved. Taking you to your results.</p>
        </div>
      </div>
    );
  }
  if (!q) return null;
  const marked = !!state.marked[q.id];

  return (
    <ExamShell
      title={title}
      timer={durationSeconds != null ? <ExamTimer seconds={seconds === null ? durationSeconds : seconds} /> : null}
      answered={counts.answeredTotal}
      total={counts.total}
      palette={view === "REVIEW" ? <PaletteLegend state={state} review /> : <QuestionPalette state={state} onJump={jump} />}
    >
      {view === "REVIEW" ? (
        <ExamReview state={state} onJump={jump} onBack={() => setView("QUESTION")} onSubmit={submit} submitting={submitting} error={error} />
      ) : (
        <section aria-labelledby="exam-question" className="rounded-qm border border-qm-border bg-qm-surface p-qm-4 shadow-qm-sm sm:p-qm-6">
          <div className="mb-qm-4 flex flex-wrap items-center gap-qm-2">
            <span className="rounded-full bg-qm-primary px-3 py-1 font-heading text-sm font-bold text-white">Question {state.current + 1} of {questions.length}</span>
            {q.marks != null && <span className="rounded-full bg-slate-100 px-3 py-1 text-sm font-semibold text-qm-muted-text">{plural(q.marks, "mark")}</span>}
            {marked && <span className="rounded-full bg-purple-100 px-3 py-1 text-sm font-semibold text-purple-900">Marked for review</span>}
          </div>
          <h2 id="exam-question" className="whitespace-pre-wrap break-words font-heading text-xl font-bold leading-snug text-qm-text">{q.content}</h2>
          {q.image && <img src={q.image} alt="" className="mt-qm-4 max-h-72 rounded-qm border border-qm-border object-contain" />}
          <div role="radiogroup" aria-labelledby="exam-question" className="mt-qm-6 space-y-qm-3">
            {q.options.map((o, i) => (
              <OptionButton key={o.value} letter={LETTERS[i]} text={o.text} shortcut={i + 1} selected={state.answers[q.id] === o.value} onSelect={() => select(o.value)} />
            ))}
          </div>
          <div className="mt-qm-6 flex flex-wrap items-center gap-qm-2 border-t border-qm-border pt-qm-4">
            <Button variant="secondary" onClick={() => dispatch({ type: "PREV" })} disabled={state.current === 0}>Previous</Button>
            <Button variant="ghost" onClick={() => dispatch({ type: "CLEAR" })} disabled={!isAnswered(state, q.id)}>Clear answer</Button>
            <Button variant="ghost" aria-pressed={marked} onClick={() => dispatch({ type: "TOGGLE_MARK" })} className={marked ? "!bg-purple-100 !text-purple-900" : ""}>
              {marked ? "Unmark review" : "Mark for review"}
            </Button>
            <Button className="ml-auto" onClick={next}>{last ? "Save & review" : "Save & next"}</Button>
          </div>
          <p className="mt-qm-3 hidden text-xs text-qm-muted-text sm:block">Keyboard: 1-4 to answer, N next, P previous.</p>
          <div className="mt-qm-4 text-right">
            <Button variant="ghost" size="sm" onClick={() => setView("REVIEW")}>Finish and review</Button>
          </div>
        </section>
      )}
    </ExamShell>
  );
};
export default ExamWindow;
