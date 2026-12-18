import React from "react";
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
  return { minutes: n, questions: n, marks: q.maxMarks != null ? Number(q.maxMarks) : n * 5 };
};

/**
 * One quiz as a card. Learners get a "Start quiz" button; admin lists pass `actions` (ActionMenu items) instead.
 */
const QuizCard = ({ quiz, startTo, actions }) => {
  const f = quizFigures(quiz);
  const meta = [
    { icon: "clock", text: plural(f.minutes, "minute") },
    { icon: "list", text: plural(f.questions, "question") },
    { icon: "star", text: plural(f.marks, "mark") },
  ];
  return (
    <article className="flex h-full flex-col rounded-qm border border-qm-border bg-qm-surface p-qm-4 shadow-qm-sm transition hover:-translate-y-0.5 hover:shadow-qm-md focus-within:shadow-qm-md">
      {quiz.category && quiz.category.title && <Badge tone="primary" className="self-start">{quiz.category.title}</Badge>}
      <h3 className="mt-2 text-lg font-bold text-qm-text">{quiz.title}</h3>
      <p className="mt-1 flex-1 text-sm text-qm-muted-text" style={{ display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden" }} title={quiz.description}>
        {quiz.description}
      </p>
      <ul className="mt-qm-3 flex flex-wrap gap-x-qm-4 gap-y-1 text-sm text-qm-muted-text">
        {meta.map((m) => (
          <li key={m.icon} className="inline-flex items-center gap-1.5"><Icon d={ICONS[m.icon]} />{m.text}</li>
        ))}
      </ul>
      <div className="mt-qm-4 flex items-center justify-between gap-qm-2">
        {actions ? <ActionMenu label={`Actions for ${quiz.title}`} actions={actions} /> : <Button to={startTo || `/quizManual?quizId=${quiz.quizId}`} aria-label={`Start quiz ${quiz.title}`}>Start quiz</Button>}
      </div>
    </article>
  );
};
export default QuizCard;
