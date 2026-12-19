import React from "react";
import Badge from "../ui/Badge";

/** How a student's attempt result reads, from the server's resultState (never the score before it is published). */
export const RESULT_LABEL = {
  IN_PROGRESS: "In progress",
  AWAITING_EVALUATION: "Awaiting evaluation",
  RESULTS_HELD: "Results held",
  PUBLISHED: "Result",
};
const fmtMarks = (n) => (n === null || n === undefined ? "-" : String(Number(n)));
export const scoreText = (result) => (result ? `${fmtMarks(result.score)} / ${fmtMarks(result.maxScore)}` : "-");

/** One chip: "Awaiting evaluation", "Results held", "In progress", or the score with Pass / Fail. */
const ResultState = ({ attempt }) => {
  const state = attempt.resultState;
  if (state === "PUBLISHED" && attempt.result) {
    const r = attempt.result;
    return (
      <span className="inline-flex flex-wrap items-center gap-1.5">
        <span className="font-heading font-bold tabular-nums text-qm-text">{scoreText(r)}</span>
        {r.passed === true && <Badge tone="success">Pass</Badge>}
        {r.passed === false && <Badge tone="danger">Fail</Badge>}
      </span>
    );
  }
  if (state === "RESULTS_HELD") return <Badge tone="primary" title={attempt.resultMessage}>Results held</Badge>;
  if (state === "IN_PROGRESS") return <Badge tone="accent">In progress</Badge>;
  return <Badge tone="warning" title={attempt.resultMessage}>Awaiting evaluation</Badge>;
};
export default ResultState;
