import React, { useEffect, useMemo, useState } from "react";
import { useLocation, useNavigate } from "react-router-dom";
import Badge from "../../components/ui/Badge";
import Button from "../../components/ui/Button";
import Card from "../../components/ui/Card";
import LoadingBlock from "../../components/ui/LoadingBlock";
import { PaletteGuide } from "../../components/exam/QuestionPalette";
import { quizFigures } from "../../components/ui/QuizCard";
import examServices from "../../services/examServices";
import useSession from "../../lib/useSession";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDateTime } from "../../lib/format";
import { plural } from "../../lib/plural";
import { startBlock } from "../../lib/quizStart";

const Fact = ({ label, children }) => (
  <div className="rounded-qm border border-qm-border bg-qm-bg p-qm-3">
    <dt className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">{label}</dt>
    <dd className="mt-1 font-heading text-lg font-bold text-qm-text">{children}</dd>
  </div>
);

const reasonText = (b) => ({
  NO_QUESTIONS: "This quiz has no questions yet.",
  EXAM_NOT_OPEN: `This exam opens on ${fmtDateTime(b.at)}.`,
  EXAM_CLOSED: `This exam closed on ${fmtDateTime(b.at)}.`,
  ATTEMPTS_EXHAUSTED: "You have used all your attempts for this quiz.",
}[b.code]);

/** The page before a quiz starts (/quizManual?quizId=..): the quiz's own figures and instructions, then "Start quiz". */
const UserQuizManualPage = () => {
  const navigate = useNavigate();
  const { search } = useLocation();
  const params = useMemo(() => new URLSearchParams(search), [search]);
  const quizId = params.get("quizId");
  const minutesParam = Number(params.get("minutes")) || 0;
  const { loggedIn, roleKey } = useSession();
  const [quiz, setQuiz] = useState(null);
  const [error, setError] = useState(null);
  usePageMeta(quiz ? quiz.title : "Quiz instructions");

  useEffect(() => {
    if (!loggedIn) navigate("/");
  }, [loggedIn, navigate]);

  useEffect(() => {
    let live = true;
    examServices.quiz(quizId)
      .then((q) => live && setQuiz(q))
      .catch((e) => live && setError((e.api && e.api.message) || "Could not load this quiz."));
    return () => { live = false; };
  }, [quizId]);

  if (error || !quiz) {
    return <div className="mx-auto max-w-3xl p-qm-6"><LoadingBlock loading={!error} error={error} /></div>;
  }

  const f = quizFigures(quiz);
  // The exam window uses the same rule: the minutes in the link, else the quiz's own, else 2 minutes a question.
  const minutes = minutesParam || (quiz.durationMinutes != null ? Number(quiz.durationMinutes) : 0);
  const shownMinutes = minutes || f.questions * 2;
  const block = startBlock(quiz);
  const staff = roleKey === "PLATFORM_ADMIN";
  const start = () => navigate(`/questions/?quizId=${quiz.quizId}&quizTitle=${encodeURIComponent(quiz.title)}${minutes ? `&minutes=${minutes}` : ""}`);

  return (
    <div className="mx-auto max-w-3xl space-y-qm-4 p-qm-4 sm:p-qm-6">
      <Card as="section" aria-labelledby="manual-title" padded={false} className="overflow-hidden">
        <div aria-hidden="true" className="h-1.5 bg-gradient-to-r from-qm-primary via-qm-primary-600 to-qm-accent" />
        <div className="p-qm-6">
          <div className="flex flex-wrap items-center gap-1.5">
            <Badge tone="accent">Before you start</Badge>
            {quiz.category && quiz.category.title && <Badge tone="primary">{quiz.category.title}</Badge>}
          </div>
          <h1 id="manual-title" className="mt-2 font-heading text-2xl font-bold text-qm-text">{quiz.title}</h1>
          {quiz.description && <p className="mt-1 whitespace-pre-wrap text-qm-muted-text">{quiz.description}</p>}
          <dl className="mt-qm-4 grid grid-cols-2 gap-qm-3 sm:grid-cols-3" aria-label="Quiz details">
            <Fact label="Time allowed">{plural(shownMinutes, "minute")}</Fact>
            <Fact label="Questions">{f.questions}</Fact>
            <Fact label="Total marks">{f.marks}</Fact>
            {quiz.passMarks != null && <Fact label="Pass marks">{Number(quiz.passMarks)}</Fact>}
            <Fact label="Attempts">{quiz.maxAttempts != null ? `${Number(quiz.attemptsUsed) || 0} of ${quiz.maxAttempts} used` : `${Number(quiz.attemptsUsed) || 0} so far, no limit`}</Fact>
            {quiz.endsAt && <Fact label="Closes">{fmtDateTime(quiz.endsAt)}</Fact>}
          </dl>
        </div>
      </Card>

      <Card as="section" aria-labelledby="manual-instructions">
        <h2 id="manual-instructions" className="font-heading text-lg font-bold text-qm-text">Instructions</h2>
        {quiz.instructions
          ? <p className="mt-qm-2 whitespace-pre-wrap break-words text-qm-text">{quiz.instructions}</p>
          : <p className="mt-qm-2 text-qm-muted-text">The quiz setter has not added any special instructions.</p>}
        <ul className="mt-qm-3 list-disc space-y-1 pl-qm-6 text-qm-text">
          <li>The timer starts the moment you click Start quiz.</li>
          <li>When the time runs out, your answers are submitted for you.</li>
          <li>You can move between questions, change answers and mark questions to review before you submit.</li>
          <li>The exam opens in full screen. Leaving full screen, switching tabs, copying, pasting and printing are blocked or recorded, and your teacher can see this.</li>
          <li>Your answers save as you go. If you close the browser or lose your connection, open the quiz again to resume; the timer keeps running.</li>
        </ul>
      </Card>

      <Card as="section" aria-labelledby="manual-palette">
        <h2 id="manual-palette" className="font-heading text-lg font-bold text-qm-text">How the question palette works</h2>
        <p className="mb-qm-3 mt-1 text-sm text-qm-muted-text">The numbered panel beside the question shows where you are. Click a number to jump to that question.</p>
        <PaletteGuide />
      </Card>

      {block && <p role="alert" className="rounded-qm border border-amber-300 bg-amber-50 p-qm-3 font-semibold text-amber-950">{reasonText(block)}{staff ? " (You can still start it as an administrator.)" : ""}</p>}
      <div className="flex justify-end gap-qm-2">
        <Button variant="secondary" onClick={() => navigate(-1)}>Back</Button>
        <Button onClick={start} disabled={!!block && !staff}>Start quiz</Button>
      </div>
    </div>
  );
};

export default UserQuizManualPage;
