import React from "react";
import OptionButton from "./OptionButton";

const LETTERS = ["A", "B", "C", "D", "E", "F", "G", "H"];
export const MAX_TEXT = 10000;

export const TYPE_HINT = {
  SINGLE_CHOICE: "Choose one answer.",
  TRUE_FALSE: "Choose True or False.",
  MULTIPLE_CHOICE: "Choose all the answers that are correct. You get the marks only if every correct answer is chosen and no wrong one.",
  SHORT_ANSWER: "Type a short answer.",
  DESCRIPTIVE: "Write your answer. Your teacher will mark it.",
};

/**
 * The answer area of one question, by type. `value`: an option id (single / true-false), an array of ids (multiple choice),
 * or text (short answer, descriptive). Calls `onPick(optionId)`, `onToggle(optionId)` or `onText(text)`.
 */
const QuestionInput = ({ question, value, onPick, onToggle, onText, labelledBy = "exam-question", disabled = false }) => {
  const type = question.type || "SINGLE_CHOICE";
  if (type === "SHORT_ANSWER") {
    return (
      <div className="mt-qm-6">
        <label htmlFor={`short-${question.id}`} className="mb-1 block text-sm font-semibold text-qm-muted-text">Your answer</label>
        <input
          id={`short-${question.id}`}
          type="text"
          autoComplete="off"
          autoCorrect="off"
          spellCheck={false}
          maxLength={500}
          disabled={disabled}
          value={typeof value === "string" ? value : ""}
          onChange={(e) => onText(e.target.value)}
          className="block w-full rounded-qm border-2 border-qm-border bg-qm-surface px-qm-4 py-qm-3 text-base text-qm-text focus:border-qm-primary-600"
          placeholder="Type your answer here"
        />
      </div>
    );
  }
  if (type === "DESCRIPTIVE") {
    const text = typeof value === "string" ? value : "";
    return (
      <div className="mt-qm-6">
        <label htmlFor={`desc-${question.id}`} className="mb-1 block text-sm font-semibold text-qm-muted-text">Your answer</label>
        <textarea
          id={`desc-${question.id}`}
          rows={9}
          maxLength={MAX_TEXT}
          disabled={disabled}
          value={text}
          onChange={(e) => onText(e.target.value)}
          className="block w-full rounded-qm border-2 border-qm-border bg-qm-surface px-qm-4 py-qm-3 text-base leading-relaxed text-qm-text focus:border-qm-primary-600"
          placeholder="Write your answer here"
        />
        <p className="mt-1 text-right text-xs tabular-nums text-qm-muted-text" aria-live="polite">{text.length} / {MAX_TEXT} characters</p>
      </div>
    );
  }
  const multi = type === "MULTIPLE_CHOICE";
  const chosen = multi ? (Array.isArray(value) ? value : []) : [value];
  return (
    <div role={multi ? "group" : "radiogroup"} aria-labelledby={labelledBy} className="mt-qm-6 space-y-qm-3">
      {multi && <p className="text-sm font-semibold text-qm-muted-text">Select all that apply.</p>}
      {question.options.map((o, i) => (
        <OptionButton
          key={o.value}
          letter={LETTERS[i]}
          text={o.text}
          shortcut={i < 9 ? i + 1 : undefined}
          multi={multi}
          disabled={disabled}
          selected={chosen.includes(o.value)}
          onSelect={() => (multi ? onToggle(o.value) : onPick(o.value))}
        />
      ))}
    </div>
  );
};
export default QuestionInput;
