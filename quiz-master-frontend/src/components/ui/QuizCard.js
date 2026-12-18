import React from "react";
import { Link } from "react-router-dom";
import Badge from "./Badge";
import Button from "./Button";
import ActionMenu from "./ActionMenu";
import { plural } from "../../lib/plural";

const Icon = ({ d }) => (
  <svg aria-hidden="true" viewBox="0 0 20 20" className="h-4 w-4 shrink-0" fill="none" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
    <path d={d} />
  </svg>
);
const ICONS = {
  clock: "M10 5v5l3 2M10 17a7 7 0 1 0 0-14 7 7 0 0 0 0 14Z",
  list: "M6 6h10M6 10h10M6 14h10M3.5 6h.01M3.5 10h.01M3.5 14h.01",
  star: "m10 3 2 4.3 4.7.6-3.4 3.2.9 4.6L10 13.4 5.8 15.7l.9-4.6L3.3 7.9 8 7.3 10 3Z",
};

/** Time, question and mark figures of a quiz, with the data we have (one minute per question, 5 marks per question unless the quiz says). */
export const quizFigures = (q) => {
  const n = Number(q.numOfQuestions) || 0;
  const minutes = q.durationMinutes != null ? Number(q.durationMinutes) : n;
  return { minutes, questions: n, marks: q.maxMarks != null ? Number(q.maxMarks) : n * 5 };
};

/**
 * One quiz as a card. Learners get a "Start quiz" button; staff lists pass `actions` (ActionMenu items) instead.
 * Optional: `badges` (status etc., shown beside the category), `note` (small line such as a countdown or the reason a quiz
 * cannot be started), `primary` (replaces the default button), `title` link target via `to`.
 */
const QuizCard = ({ quiz, startTo, actions, badges, note, primary, to }) => {
  const f = quizFigures(quiz);
  const meta = [
    { icon: "clock", text: plural(f.minutes, "minute") },
    { icon: "list", text: plural(f.questions, "question") },
    { icon: "star", text: plural(f.marks, "mark") },
  ];
  return (
    <article className="group relative flex h-full flex-col overflow-hidden rounded-qm border border-qm-border bg-qm-surface shadow-qm-sm transition duration-200 hover:-translate-y-0.5 hover:shadow-qm-md focus-within:shadow-qm-md">
      <div aria-hidden="true" className="h-1.5 bg-gradient-to-r from-qm-primary via-qm-primary-600 to-qm-accent" />
      <div className="flex flex-1 flex-col p-qm-4">
        <div className="flex flex-wrap items-center gap-1.5">
          {quiz.category && quiz.category.title && <Badge tone="primary">{quiz.category.title}</Badge>}
          {badges}
        </div>
        <h3 className="mt-2 text-lg font-bold leading-snug text-qm-text">
          {to ? <Link to={to} className="text-qm-text no-underline hover:text-qm-primary">{quiz.title}</Link> : quiz.title}
        </h3>
        {quiz.description && (
          <p className="mt-1 flex-1 text-sm text-qm-muted-text" style={{ display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden" }} title={quiz.description}>
            {quiz.description}
          </p>
        )}
        <ul className="mt-qm-3 flex flex-wrap gap-x-qm-4 gap-y-1 text-sm text-qm-muted-text">
          {meta.map((m) => (
            <li key={m.icon} className="inline-flex items-center gap-1.5"><Icon d={ICONS[m.icon]} />{m.text}</li>
          ))}
        </ul>
        {note && <div className="mt-qm-3 text-sm">{note}</div>}
        <div className="mt-qm-4 flex items-center justify-between gap-qm-2">
          {primary || (actions ? <ActionMenu label={`Actions for ${quiz.title}`} actions={actions} /> : <Button to={startTo || `/quizManual?quizId=${quiz.quizId}`} aria-label={`Start quiz ${quiz.title}`}>Start quiz</Button>)}
          {primary && actions && <ActionMenu label={`Actions for ${quiz.title}`} actions={actions} />}
        </div>
      </div>
    </article>
  );
};
export default QuizCard;
