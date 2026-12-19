import React from "react";
import Badge from "../ui/Badge";
import cx from "../ui/cx";
import DescriptiveMarking from "./DescriptiveMarking";
import { plural } from "../../lib/plural";

const TYPE_LABEL = { SINGLE_CHOICE: "Single choice", MULTIPLE_CHOICE: "Multiple choice", TRUE_FALSE: "True / False", SHORT_ANSWER: "Short answer", DESCRIPTIVE: "Descriptive" };
const num = (v) => (v === null || v === undefined ? "-" : String(Number(v)));

/** One question of an attempt for the person marking it: the question, what the student answered, the correct answer, the marks. */
const AttemptAnswerCard = ({ attemptId, answer, canMark, onSaved }) => {
  const a = answer;
  const hasOptions = (a.options || []).length > 0;
  const unanswered = !a.visited && !(a.selectedOptionIds || []).length && !a.textAnswer;
  return (
    <article className="rounded-qm border border-qm-border bg-qm-surface p-qm-4 shadow-qm-sm" aria-label={`Question ${a.position}`}>
      <div className="flex flex-wrap items-center gap-1.5">
        <span className="rounded-full bg-qm-primary px-3 py-0.5 font-heading text-sm font-bold text-white">Q{a.position}</span>
        <Badge>{TYPE_LABEL[a.type] || a.type}</Badge>
        <Badge tone="primary">{plural(a.marks, "mark")}</Badge>
        {a.correct === true && <Badge tone="success">Correct</Badge>}
        {a.correct === false && <Badge tone="danger">Wrong</Badge>}
        {a.needsEvaluation && <Badge tone="warning">Needs marking</Badge>}
        {unanswered && <Badge>Not answered</Badge>}
        <span className="ml-auto font-heading font-bold tabular-nums" data-testid={`final-${a.questionId}`}>{num(a.finalMarks)} / {num(a.marks)}</span>
      </div>
      <p className="mt-qm-3 whitespace-pre-wrap break-words font-semibold text-qm-text">{a.text}</p>

      {hasOptions && (
        <ul className="mt-qm-3 space-y-1.5" aria-label="Options">
          {a.options.map((o) => (
            <li
              key={o.id}
              className={cx(
                "flex items-center gap-2 rounded-qm border px-3 py-2 text-sm",
                o.correct ? "border-green-400 bg-green-50 text-green-900" : o.selected ? "border-red-300 bg-red-50 text-red-900" : "border-qm-border bg-qm-surface text-qm-text"
              )}
            >
              <span className="flex-1 break-words">{o.text}</span>
              {o.selected && <Badge tone={o.correct ? "success" : "danger"}>Chosen</Badge>}
              {o.correct && <Badge tone="success">Correct answer</Badge>}
            </li>
          ))}
        </ul>
      )}

      {(a.type === "SHORT_ANSWER" || a.type === "DESCRIPTIVE") && (
        <div className="mt-qm-3">
          <p className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">Student's answer</p>
          <p className="mt-1 whitespace-pre-wrap break-words rounded-qm border border-qm-border bg-qm-bg p-qm-3 text-qm-text">{a.textAnswer ? a.textAnswer : <span className="text-qm-muted-text">No answer</span>}</p>
        </div>
      )}
      {a.type === "SHORT_ANSWER" && (a.acceptedAnswers || []).length > 0 && (
        <p className="mt-qm-2 text-sm text-qm-text"><span className="font-semibold">Accepted answers:</span> {a.acceptedAnswers.map((x) => x.answer + (x.caseSensitive ? " (case matters)" : "")).join(", ")}</p>
      )}
      {a.explanation && <p className="mt-qm-2 text-sm text-qm-muted-text"><span className="font-semibold">Explanation:</span> {a.explanation}</p>}

      <p className="mt-qm-3 text-sm text-qm-muted-text">
        {a.type === "DESCRIPTIVE"
          ? a.awardedMarks != null ? `Marked: ${num(a.awardedMarks)} of ${num(a.marks)}.` : "Not marked yet."
          : `Automatic marks: ${num(a.autoMarks)}${a.negativeMarks != null && Number(a.negativeMarks) > 0 ? ` (wrong answer loses ${num(a.negativeMarks)} when negative marking is on)` : ""}.`}
      </p>
      {a.type === "DESCRIPTIVE" && <DescriptiveMarking attemptId={attemptId} answer={a} disabled={!canMark} onSaved={onSaved} />}
    </article>
  );
};
export default AttemptAnswerCard;
