import React, { useCallback, useEffect, useReducer, useRef, useState } from "react";
import Button from "../ui/Button";
import cx from "../ui/cx";
import ExamShell from "./ExamShell";
import ExamTimer from "./ExamTimer";
import ExamReview from "./ExamReview";
import QuestionInput, { TYPE_HINT } from "./QuestionInput";
import QuestionPalette, { PaletteLegend } from "./QuestionPalette";
import useCountdown from "./useCountdown";
import useServerCountdown from "./useServerCountdown";
import { answerSheet, examReducer, initialExam, isAnswered, paletteCounts } from "../../lib/examPalette";
import { plural } from "../../lib/plural";

const typingTarget = (el) => !!el && (el.tagName === "TEXTAREA" || el.tagName === "SELECT" || (el.tagName === "INPUT" && el.type !== "checkbox" && el.type !== "radio"));
const hasOptions = (q) => !q.type || q.type === "SINGLE_CHOICE" || q.type === "TRUE_FALSE" || q.type === "MULTIPLE_CHOICE";

/** What the server stores for one question, from the window's state. */
export const savedShape = (q, state) => {
  const v = state.answers[q.id];
  const base = { markedForReview: !!state.marked[q.id], visited: !!state.opened[q.id] };
  if (hasOptions(q)) return { ...base, selectedOptionIds: Array.isArray(v) ? v : v !== undefined && v !== null ? [v] : [], textAnswer: null };
  return { ...base, selectedOptionIds: [], textAnswer: typeof v === "string" ? v : "" };
};

/**
 * The exam window. State machines: palette (lib/examPalette reducer) and view QUESTION <-> REVIEW -> SUBMITTED.
 * `questions`: [{id, type?, content, image, marks, options:[{value,text}]}]; types SINGLE_CHOICE (default), TRUE_FALSE,
 * MULTIPLE_CHOICE, SHORT_ANSWER, DESCRIPTIVE.
 * Time: `durationSeconds` (legacy, counted on this device) or `deadlineAt` + `serverNow` (counted on the server's clock).
 * `onSubmit(answerSheet)` returns a promise; it runs once on Submit, or when the time reaches 0 (a failed submit can be retried).
 * `initial` restores a resumed attempt; `onPosition(index)` reports the question the student is on; `onChange(questionId, savedShape)` reports every change (the autosave hook listens);
 * `status` is the Saved / Saving / Offline indicator; `blurred` hides the question while the student is away;
 * `renderDone(result)` replaces the "Quiz submitted" panel; `warnOnLeave={false}` when the caller handles leaving the page.
 * Keyboard: 1-9 answer, Up/Down move the answer, N / Right next, P / Left previous.
 */
const ExamWindow = ({
  title, questions, durationSeconds, deadlineAt, serverNow, onSubmit, initial, onChange, onPosition, status, blurred = false,
  renderDone, warnOnLeave = true, watermark,
}) => {
  const [state, dispatch] = useReducer(examReducer, undefined, () => initialExam(questions.map((q) => q.id), initial));
  const [view, setView] = useState("QUESTION");
  const [submitting, setSubmitting] = useState(false);
  const [error, setError] = useState(null);
  const [done, setDone] = useState(false);
  const [result, setResult] = useState(null);
  const stateRef = useRef(state);
  stateRef.current = state;
  const busy = useRef(false);

  const submit = useCallback(async () => {
    if (busy.current || done) return;
    busy.current = true;
    setSubmitting(true);
    setError(null);
    try {
      const out = await onSubmit(answerSheet(stateRef.current));
      setResult(out);
      setDone(true);
    } catch (e) {
      setError((e && e.api && e.api.message) || "The quiz could not be submitted. Check your connection and try again.");
      setView("REVIEW");
    } finally {
      busy.current = false;
      setSubmitting(false);
    }
  }, [onSubmit, done]);

  const serverSeconds = useServerCountdown(deadlineAt || null, serverNow, submit);
  const localSeconds = useCountdown(deadlineAt ? null : durationSeconds, submit);
  const seconds = deadlineAt ? serverSeconds : localSeconds;
  const hasClock = deadlineAt ? true : durationSeconds != null;

  useEffect(() => {
    if (done || !warnOnLeave) return undefined;
    const warn = (e) => { e.preventDefault(); e.returnValue = ""; };
    window.addEventListener("beforeunload", warn);
    return () => window.removeEventListener("beforeunload", warn);
  }, [done, warnOnLeave]);

  // Report every changed question (opened, answered, marked) so the caller can save it.
  const sent = useRef(null);
  if (sent.current === null) {
    sent.current = {};
    questions.forEach((q) => { sent.current[q.id] = JSON.stringify(savedShape(q, state)); });
  }
  useEffect(() => {
    if (!onChange) return;
    questions.forEach((q) => {
      const shape = savedShape(q, state);
      const key = JSON.stringify(shape);
      if (sent.current[q.id] !== key) {
        sent.current[q.id] = key;
        onChange(q.id, shape);
      }
    });
  }, [state, questions, onChange]);

  useEffect(() => { if (onPosition) onPosition(state.current); }, [state.current, onPosition]); // eslint-disable-line react-hooks/exhaustive-deps

  const q = questions[state.current];
  const last = state.current === questions.length - 1;

  const select = useCallback((value) => dispatch({ type: "ANSWER", value }), []);
  const toggle = useCallback((value) => dispatch({ type: "TOGGLE_OPTION", value }), []);
  const next = useCallback(() => (last ? setView("REVIEW") : dispatch({ type: "NEXT" })), [last]);

  useEffect(() => {
    if (view !== "QUESTION" || done) return undefined;
    const onKey = (e) => {
      if (e.ctrlKey || e.metaKey || e.altKey || typingTarget(e.target)) return;
      const cur = questions[stateRef.current.current];
      if (!cur) return;
      const choice = hasOptions(cur);
      const multi = cur.type === "MULTIPLE_CHOICE";
      if (choice && /^[1-9]$/.test(e.key)) {
        const opt = cur.options[Number(e.key) - 1];
        if (opt) { e.preventDefault(); if (multi) toggle(opt.value); else select(opt.value); }
      } else if (choice && !multi && (e.key === "ArrowDown" || e.key === "ArrowUp")) {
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
  }, [view, done, questions, select, toggle]);

  // Switching between the question and the review screen starts at the top of the content, never behind the sticky bar.
  useEffect(() => {
    // Back to the top so the question header is never hidden under the sticky bar (its height varies by screen size).
    if (typeof window.scrollTo === "function") { try { window.scrollTo({ top: 0 }); } catch (e) { /* jsdom */ } }
  }, [view]);

  const counts = paletteCounts(state);
  const jump = (i) => { dispatch({ type: "GO", index: i }); setView("QUESTION"); };

  if (done) {
    if (renderDone) return renderDone(result);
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
  const value = state.answers[q.id];
  const typed = q.type === "SHORT_ANSWER" || q.type === "DESCRIPTIVE";

  return (
    <div className="qm-exam-root relative">
      <div className={cx("transition duration-150", blurred && "pointer-events-none select-none blur-2xl")} aria-hidden={blurred || undefined} data-testid="exam-content" data-blurred={blurred ? "true" : "false"}>
        <ExamShell
          title={title}
          timer={hasClock ? (
            <div className="flex flex-wrap items-center gap-qm-3">
              {status}
              <ExamTimer seconds={seconds === null ? durationSeconds || 0 : seconds} />
            </div>
          ) : status}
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
                {q.type === "MULTIPLE_CHOICE" && <span className="rounded-full bg-teal-100 px-3 py-1 text-sm font-semibold text-teal-900">More than one answer</span>}
                {marked && <span className="rounded-full bg-purple-100 px-3 py-1 text-sm font-semibold text-purple-900">Marked for review</span>}
              </div>
              <h2 id="exam-question" className="whitespace-pre-wrap break-words font-heading text-xl font-bold leading-snug text-qm-text">{q.content}</h2>
              {q.type && TYPE_HINT[q.type] && <p className="mt-1 text-sm text-qm-muted-text">{TYPE_HINT[q.type]}</p>}
              {q.image && <img src={q.image} alt="" className="mt-qm-4 max-h-72 rounded-qm border border-qm-border object-contain" draggable={false} />}
              <QuestionInput
                key={q.id}
                question={q}
                value={value}
                onPick={select}
                onToggle={toggle}
                onText={(text) => dispatch({ type: "ANSWER_TEXT", value: text })}
              />
              <div className="mt-qm-6 flex flex-wrap items-center gap-qm-2 border-t border-qm-border pt-qm-4">
                <Button variant="secondary" onClick={() => dispatch({ type: "PREV" })} disabled={state.current === 0}>Previous</Button>
                <Button variant="ghost" onClick={() => dispatch({ type: "CLEAR" })} disabled={!isAnswered(state, q.id) && !(typed && value)}>Clear answer</Button>
                <Button variant="ghost" aria-pressed={marked} onClick={() => dispatch({ type: "TOGGLE_MARK" })} className={marked ? "!bg-purple-100 !text-purple-900" : ""}>
                  {marked ? "Unmark review" : "Mark for review"}
                </Button>
                <Button className="ml-auto" onClick={next}>{last ? "Save & review" : "Save & next"}</Button>
              </div>
              {!typed && <p className="mt-qm-3 hidden text-xs text-qm-muted-text sm:block">Keyboard: 1-4 to answer, N next, P previous.</p>}
              <div className="mt-qm-4 text-right">
                <Button variant="ghost" size="sm" onClick={() => setView("REVIEW")}>Finish and review</Button>
              </div>
            </section>
          )}
        </ExamShell>
      </div>
      {watermark}
    </div>
  );
};
export default ExamWindow;
