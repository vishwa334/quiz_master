import React from "react";
import Card from "../../ui/Card";
import Badge from "../../ui/Badge";
import OptionButton from "../../exam/OptionButton";
import { fmtDateTime } from "../../../lib/format";
import { plural } from "../../../lib/plural";
import { typeLabel } from "../../../lib/questionRules";
import { effectiveMarks } from "./QuizQuestionsTab";

const LETTERS = "ABCDEFGHIJ";

/** Quiz builder, Preview tab: the quiz as a student will see it, with the correct answers marked for the author. */
const QuizPreviewTab = ({ quiz, items }) => (
  <div className="max-w-3xl space-y-qm-4">
    <Card>
      <h2 className="font-heading text-xl font-bold">{quiz.title}</h2>
      {quiz.instructions && <p className="mt-2 whitespace-pre-wrap text-qm-muted-text">{quiz.instructions}</p>}
      <ul className="mt-qm-3 flex flex-wrap gap-x-qm-4 gap-y-1 text-sm text-qm-muted-text">
        <li>{quiz.durationMinutes ? plural(quiz.durationMinutes, "minute") : "No duration set"}</li>
        <li>{plural(items.length, "question")}</li>
        <li>{plural(items.reduce((s, i) => s + effectiveMarks(i), 0), "mark")}</li>
        {quiz.passMarks != null && <li>Pass at {plural(quiz.passMarks, "mark")}</li>}
        {quiz.startsAt && <li>Opens {fmtDateTime(quiz.startsAt)}</li>}
        {quiz.endsAt && <li>Closes {fmtDateTime(quiz.endsAt)}</li>}
      </ul>
    </Card>
    {items.length === 0 && <p className="text-qm-muted-text">Add questions to see the preview.</p>}
    {items.map((it, i) => (
      <Card key={it.questionId} aria-label={`Preview of question ${i + 1}`}>
        <div className="mb-qm-2 flex flex-wrap items-center gap-2">
          <Badge tone="primary">Question {i + 1}</Badge>
          <Badge>{typeLabel(it.question.type)}</Badge>
          <Badge tone="neutral">{plural(effectiveMarks(it), "mark")}</Badge>
        </div>
        <p className="whitespace-pre-wrap font-heading text-lg font-bold">{it.question.content}</p>
        <div className="mt-qm-3 space-y-qm-2">
          {(it.question.options || []).map((o, k) => (
            <OptionButton key={k} letter={LETTERS[k]} text={o.text} correct={o.correct} selected={false} disabled multi={it.question.type === "MULTIPLE_CHOICE"} />
          ))}
          {it.question.type === "SHORT_ANSWER" && <p className="text-sm text-qm-muted-text">Accepted answers: {(it.question.acceptedAnswers || []).map((a) => a.answer).join(", ")}</p>}
          {it.question.type === "DESCRIPTIVE" && <p className="text-sm text-qm-muted-text">Students write a long answer.</p>}
        </div>
      </Card>
    ))}
  </div>
);
export default QuizPreviewTab;
