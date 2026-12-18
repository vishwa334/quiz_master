import React, { useId, useState } from "react";

/**
 * Tags typed one by one (Enter or comma adds, Backspace on an empty box removes the last).
 * Duplicates (ignoring case) and tags over `maxLength` are refused with a message; at most `max` tags.
 */
const TagInput = ({ label, tags, onChange, max = 10, maxLength = 40, hint, error }) => {
  const id = `t${useId().replace(/:/g, "")}`;
  const [text, setText] = useState("");
  const [problem, setProblem] = useState("");

  const add = (raw) => {
    const t = raw.trim();
    if (!t) return;
    if (t.length > maxLength) return setProblem(`Each tag can have up to ${maxLength} characters.`);
    if (tags.length >= max) return setProblem(`You can add up to ${max} tags.`);
    if (tags.some((x) => x.toLowerCase() === t.toLowerCase())) return setProblem("That tag is already added.");
    setProblem("");
    setText("");
    onChange([...tags, t]);
  };
  const onKey = (e) => {
    if (e.key === "Enter" || e.key === ",") {
      e.preventDefault();
      add(text);
    } else if (e.key === "Backspace" && !text && tags.length) {
      onChange(tags.slice(0, -1));
    }
  };
  const shown = error || problem;
  return (
    <div className="mb-qm-4">
      <label htmlFor={id} className="mb-1 block text-sm font-semibold text-qm-text">{label}</label>
      <ul className="mb-2 flex flex-wrap gap-2" aria-label={`${label} added`}>
        {tags.map((t) => (
          <li key={t} className="inline-flex items-center gap-1 rounded-full bg-indigo-100 px-3 py-1 text-sm font-semibold text-indigo-900">
            {t}
            <button type="button" aria-label={`Remove ${t}`} className="rounded-full px-1 hover:bg-indigo-200" onClick={() => onChange(tags.filter((x) => x !== t))}>x</button>
          </li>
        ))}
      </ul>
      <div className="flex gap-qm-2">
        <input
          id={id}
          value={text}
          maxLength={maxLength + 10}
          onChange={(e) => setText(e.target.value)}
          onKeyDown={onKey}
          disabled={tags.length >= max}
          aria-invalid={shown ? "true" : undefined}
          aria-describedby={`${id}-hint`}
          className="block w-full rounded-qm border border-slate-400 bg-qm-surface px-3 py-2 text-qm-text"
        />
        <button type="button" className="rounded-qm border border-qm-primary px-4 py-2 text-sm font-semibold text-qm-primary hover:bg-indigo-50" onClick={() => add(text)} disabled={tags.length >= max}>Add</button>
      </div>
      <p id={`${id}-hint`} className="mt-1 text-sm text-qm-muted-text">{hint || `Up to ${max} tags, ${maxLength} characters each. ${tags.length} of ${max} used.`}</p>
      {shown && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{shown}</p>}
    </div>
  );
};
export default TagInput;
