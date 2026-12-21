import React from "react";
import cx from "../ui/cx";

/** A large tappable answer option. `letter` is the A/B/C/D badge, `shortcut` the keyboard number. Works as a radio (single) or checkbox (multi). */
const OptionButton = ({ letter, text, selected = false, onSelect, disabled = false, multi = false, shortcut, correct = false }) => (
  <button
    type="button"
    role={multi ? "checkbox" : "radio"}
    aria-checked={selected}
    disabled={disabled}
    onClick={onSelect}
    className={cx(
      "group flex w-full items-center gap-qm-3 rounded-qm border-2 px-qm-4 py-qm-3 text-left transition duration-150",
      "min-h-[3.5rem] focus:outline-none focus-visible:ring-2 focus-visible:ring-qm-primary-600 focus-visible:ring-offset-2",
      selected ? "border-qm-primary bg-indigo-50 shadow-qm-sm" : "border-qm-border bg-qm-surface hover:border-indigo-300 hover:bg-slate-50",
      correct && "border-green-600 bg-green-50",
      disabled && "cursor-default"
    )}
  >
    <span
      aria-hidden="true"
      className={cx(
        "flex h-9 w-9 shrink-0 items-center justify-center font-heading text-sm font-bold transition-colors",
        multi ? "rounded-md" : "rounded-full",
        selected ? "bg-qm-primary text-white" : "bg-slate-100 text-qm-muted-text group-hover:bg-indigo-100"
      )}
    >
      {selected ? (
        <svg viewBox="0 0 20 20" className="h-5 w-5" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round"><path d="m4.5 10.5 3.5 3.5 7.5-8" /></svg>
      ) : letter}
    </span>
    <span className="min-w-0 flex-1 break-words text-base text-qm-text">{text}</span>
    {shortcut && <kbd aria-hidden="true" className="hidden rounded border border-qm-border bg-slate-50 px-1.5 py-0.5 text-xs text-qm-muted-text sm:inline">{shortcut}</kbd>}
  </button>
);
export default OptionButton;
