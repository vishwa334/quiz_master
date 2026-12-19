import React, { useCallback, useMemo, useState } from "react";
import { Link } from "react-router-dom";
import Button from "../ui/Button";
import LoadingBlock from "../ui/LoadingBlock";
import cx from "../ui/cx";
import ExamWindow from "./ExamWindow";
import ExamWatermark from "./ExamWatermark";
import ExamResultPanel from "./ExamResultPanel";
import useExamIntegrity, { enterFullscreen, fullscreenSupported, useEventBatcher } from "./useExamIntegrity";
import examServices from "../../services/examServices";
import BuyButton from "../payments/BuyButton";
import useAutosave from "../../lib/useAutosave";
import useSession from "../../lib/useSession";
import { fullName } from "../../lib/session";

const HUMAN = {
  ATTEMPTS_EXHAUSTED: "You have used all your attempts for this quiz.",
  EXAM_NOT_OPEN: "This exam has not opened yet.",
  EXAM_CLOSED: "This exam is closed.",
  PAYMENT_REQUIRED: "This quiz is paid. Buy it to start.",
  EMAIL_NOT_VERIFIED: "Please verify your email address before you start. Open the link we emailed you, or leave the exam and use \"Resend link\" in the yellow bar at the top of the app.",
};

/** The server's attempt -> what ExamWindow shows. */
export const toWindowQuestions = (attempt) =>
  (attempt.questions || []).map((q) => ({
    id: q.id,
    type: q.type,
    content: q.text,
    image: q.imageUrl && /^(https?:)?\/|^data:image\//.test(q.imageUrl) ? q.imageUrl : null,
    marks: q.marks != null ? Number(q.marks) : null,
    options: (q.options || []).map((o) => ({ value: o.id, text: o.text })),
  }));

const posKey = (id) => `qm.exam.pos.${id}`;

/** The saved answers of a resumed attempt -> the window's state (answers, marked, opened, position). */
export const restoreFrom = (attempt) => {
  const answers = {};
  const marked = {};
  const opened = {};
  let lastOpened = 0;
  (attempt.questions || []).forEach((q, i) => {
    const s = q.answer;
    if (!s) return;
    if (q.type === "SHORT_ANSWER" || q.type === "DESCRIPTIVE") {
      if (s.textAnswer && s.textAnswer.trim() !== "") answers[q.id] = s.textAnswer;
    } else if (q.type === "MULTIPLE_CHOICE") {
      if ((s.selectedOptionIds || []).length) answers[q.id] = s.selectedOptionIds;
    } else if ((s.selectedOptionIds || []).length) answers[q.id] = s.selectedOptionIds[0];
    if (s.markedForReview) marked[q.id] = true;
    if (s.visited || answers[q.id] !== undefined) { opened[q.id] = true; lastOpened = i; }
  });
  let current = lastOpened;
  try {
    const saved = Number(window.sessionStorage.getItem(posKey(attempt.id)));
    if (Number.isInteger(saved) && saved >= 0 && saved < (attempt.questions || []).length && window.sessionStorage.getItem(posKey(attempt.id)) !== null) current = saved;
  } catch (e) { /* no storage: the last opened question is used */ }
  return { answers, marked, opened, current };
};

const SaveIndicator = ({ status }) => {
  const map = {
    saved: ["Saved", "text-green-800 bg-green-50 ring-green-200", "m4.5 10.5 3.5 3.5 7.5-8"],
    saving: ["Saving...", "text-indigo-800 bg-indigo-50 ring-indigo-200", "M10 4v3m0 6v3M4 10h3m6 0h3"],
    offline: ["Offline - will retry", "text-amber-900 bg-amber-100 ring-amber-300", "M10 6v5m0 3h.01"],
    idle: ["Saved", "text-green-800 bg-green-50 ring-green-200", "m4.5 10.5 3.5 3.5 7.5-8"],
  };
  const [text, tone, path] = map[status] || map.idle;
  return (
    <span role="status" aria-live="polite" data-testid="save-status" data-status={status} className={cx("inline-flex items-center gap-1.5 rounded-full px-3 py-1 text-sm font-semibold ring-1", tone)}>
      <svg aria-hidden="true" viewBox="0 0 20 20" className={cx("h-4 w-4", status === "saving" && "animate-spin")} fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d={path} /></svg>
      {text}
    </span>
  );
};

/** Overlay shown when the student leaves full screen; the exam stays blurred behind it until they return. */
const FullscreenOverlay = ({ onReturn, first = false }) => (
  <div role="alertdialog" aria-modal="true" aria-labelledby="fs-title" className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/80 p-qm-4">
    <div className="w-full max-w-md rounded-qm bg-qm-surface p-qm-6 text-center shadow-qm-md">
      <h2 id="fs-title" className="font-heading text-xl font-bold text-qm-text">{first ? "Full screen is required" : "Return to full screen"}</h2>
      <p className="mt-2 text-qm-muted-text">This exam must be taken in full screen. Leaving it is recorded and your teacher can see it. The timer keeps running.</p>
      <Button size="lg" className="mt-qm-4" onClick={onReturn}>Return to full screen</Button>
    </div>
  </div>
);

/** The running attempt: autosave, clock, integrity, submit. `attempt` is the server's AttemptView (IN_PROGRESS). */
const AttemptRunner = ({ attempt }) => {
  const { user } = useSession();
  const [clock, setClock] = useState({ serverNow: attempt.serverNow, deadlineAt: attempt.deadlineAt });
  const [final, setFinal] = useState(null);
  const [submitted, setSubmitted] = useState(false);
  const questions = useMemo(() => toWindowQuestions(attempt), [attempt]);
  const initial = useMemo(() => restoreFrom(attempt), [attempt]);

  const events = useEventBatcher(useCallback((batch) => examServices.sendEvents(attempt.id, batch), [attempt.id]));
  const autosave = useAutosave({
    save: (qid, payload) => examServices.saveAnswer(attempt.id, qid, payload),
    saveBatch: (answers) => examServices.saveAnswers(attempt.id, answers),
    storageKey: `qm.exam.queue.${attempt.id}`,
    onSaved: (r) => { if (r && r.deadlineAt) setClock({ serverNow: r.serverNow, deadlineAt: r.deadlineAt }); },
    onClosed: () => examServices.getAttempt(attempt.id).then(setFinal).catch(() => {}),
  });

  const integrity = useExamIntegrity({
    active: !submitted && !final,
    log: events.log,
    onLeave: () => { const left = events.drain(); if (left.length) examServices.leaveBeacon(attempt.id, left); },
  });

  // remember where the student is, so a reload comes back to the same question
  const onChange = autosave.queue;
  const onPosition = useCallback((index) => {
    try { window.sessionStorage.setItem(posKey(attempt.id), String(index)); } catch (e) { /* no storage: the last opened question is used */ }
  }, [attempt.id]);

  const submit = useCallback(async () => {
    // never blocks: a slow or failing save must not keep the student from submitting
    await Promise.race([autosave.flush().catch(() => false), new Promise((r) => setTimeout(r, 4000))]);
    await Promise.race([events.flush(), new Promise((r) => setTimeout(r, 1500))]);
    const out = await examServices.submitAttempt(attempt.id);
    setSubmitted(true);
    try { if (document.fullscreenElement && document.exitFullscreen) document.exitFullscreen(); } catch (e) { /* ignore */ }
    return out;
  }, [attempt.id, autosave, events]);

  const returnToFullscreen = () => enterFullscreen().catch(() => {});

  if (final) return <ExamResultPanel attempt={final} />;
  return (
    <>
      <ExamWindow
        title={attempt.quizTitle}
        questions={questions}
        deadlineAt={clock.deadlineAt}
        serverNow={clock.serverNow}
        initial={initial}
        onChange={onChange}
        onPosition={onPosition}
        onSubmit={submit}
        status={<SaveIndicator status={autosave.status} />}
        blurred={integrity.blurred || integrity.needsFullscreen}
        warnOnLeave={false}
        renderDone={(out) => <ExamResultPanel attempt={out || attempt} />}
        watermark={<ExamWatermark name={fullName(user)} username={user && user.username} attemptId={attempt.id} />}
      />
      {integrity.needsFullscreen && <FullscreenOverlay onReturn={returnToFullscreen} />}
    </>
  );
};

/**
 * The exam route's content. Step 1 (gate): rules and one button, "Enter full screen to begin" (the browser only allows
 * full screen from a click). Step 2: start or resume the attempt on the server. Step 3: the running attempt.
 */
const AttemptExam = ({ quizId, attemptId, quizTitle }) => {
  const [phase, setPhase] = useState("GATE");
  const [attempt, setAttempt] = useState(null);
  const [error, setError] = useState(null);
  const [errorCode, setErrorCode] = useState(null);
  const canFull = fullscreenSupported();
  const resuming = !!attemptId;

  const begin = async () => {
    setError(null);
    setErrorCode(null);
    if (canFull) {
      // Never let a full-screen request that never settles (some embedded browsers) hold the exam back.
      try { await Promise.race([enterFullscreen(), new Promise((r) => setTimeout(r, 1500))]); } catch (e) { /* the overlay asks again once the exam is open */ }
    }
    setPhase("LOADING");
    try {
      const view = quizId ? await examServices.startAttempt(quizId) : await examServices.getAttempt(attemptId);
      setAttempt(view);
      setPhase("RUN");
    } catch (e) {
      const api = e && e.api;
      setError((api && (HUMAN[api.code] || api.message)) || "Could not start the quiz. Please try again.");
      setErrorCode((api && api.code) || null);
      setPhase("ERROR");
      try { if (document.fullscreenElement && document.exitFullscreen) document.exitFullscreen(); } catch (x) { /* ignore */ }
    }
  };

  if (phase === "RUN" && attempt) {
    if (attempt.status !== "IN_PROGRESS") return <ExamResultPanel attempt={attempt} />;
    return <AttemptRunner attempt={attempt} />;
  }
  if (phase === "LOADING") return <LoadingBlock loading />;
  if (phase === "ERROR") {
    return (
      <div className="mx-auto max-w-lg p-qm-6 text-center">
        <p role="alert" className="font-semibold text-qm-danger">{error}</p>
        <div className="mt-qm-4 flex justify-center gap-qm-3">
          {errorCode === "PAYMENT_REQUIRED" && quizId && <BuyButton quizId={quizId} size="md" />}
          <Button variant="secondary" onClick={() => setPhase("GATE")}>Try again</Button>
          <Button variant="ghost" to="/my-exams">Back to my exams</Button>
        </div>
      </div>
    );
  }
  return (
    <div className="flex min-h-screen items-center justify-center bg-gradient-to-b from-indigo-50/70 to-qm-bg p-qm-4">
      <section aria-labelledby="gate-title" className="w-full max-w-lg rounded-qm border border-qm-border bg-qm-surface p-qm-8 shadow-qm-md">
        <h1 id="gate-title" className="font-heading text-2xl font-bold text-qm-text">{resuming ? "Resume" : "Ready to begin"}: {quizTitle}</h1>
        <ul className="mt-qm-4 list-disc space-y-1 pl-qm-6 text-qm-text">
          {resuming && <li>Your earlier answers are kept. The timer never stopped, so the time left is what remains.</li>}
          <li>{canFull ? "The exam opens in full screen. Leaving full screen is recorded." : "Stay on this page until you submit."}</li>
          <li>Switching tabs, copying, pasting and printing are blocked and recorded.</li>
          <li>Your answers are saved as you go. If your connection drops, the exam keeps going and saves when you are back.</li>
        </ul>
        <div className="mt-qm-6 flex flex-wrap justify-end gap-qm-3">
          <Link to="/my-exams" className="inline-flex items-center px-3 py-2 text-sm font-semibold">Not now</Link>
          <Button size="lg" onClick={begin}>{canFull ? "Enter full screen to begin" : resuming ? "Resume exam" : "Start exam"}</Button>
        </div>
      </section>
    </div>
  );
};
export default AttemptExam;
