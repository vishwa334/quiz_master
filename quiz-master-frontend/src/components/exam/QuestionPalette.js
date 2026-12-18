import React from "react";
import cx from "../ui/cx";
import { PALETTE, PALETTE_ORDER, paletteCounts, questionState, isAnswered } from "../../lib/examPalette";

/** Colour AND an icon for every state, so the meaning never relies on colour alone. */
const STYLE = {
  ANSWERED: "bg-green-600 text-white border-green-700",
  OPENED: "bg-amber-300 text-amber-950 border-amber-400",
  SKIPPED: "bg-red-600 text-white border-red-700",
  MARKED: "bg-purple-600 text-white border-purple-700",
  UNVISITED: "bg-slate-200 text-slate-700 border-slate-300",
};
const ICON_PATH = {
  check: "m4.5 10.5 3.5 3.5 7.5-8",
  cross: "m5.5 5.5 9 9m0-9-9 9",
  flag: "M5 17V4m0 0h9l-2 3.5L14 11H5",
  dot: "M10 10h.01",
  ring: "",
};
const StateIcon = ({ name, className = "h-3 w-3" }) => (
  <svg aria-hidden="true" viewBox="0 0 20 20" className={className} fill="none" stroke="currentColor" strokeWidth="2.4" strokeLinecap="round" strokeLinejoin="round">
    {name === "ring" ? <circle cx="10" cy="10" r="5" /> : name === "dot" ? <circle cx="10" cy="10" r="4" fill="currentColor" /> : <path d={ICON_PATH[name]} />}
  </svg>
);

export const stateLabel = (state, id, opts) => {
  const s = questionState(state, id, opts);
  const extra = s === "MARKED" ? (isAnswered(state, id) ? ", answered" : ", not answered") : "";
  return `${PALETTE[s].label}${extra}`;
};

/** Legend with a live count per state. */
export const PaletteLegend = ({ state, review }) => {
  const counts = paletteCounts(state, { review });
  return (
    <ul aria-label="Legend" className="grid grid-cols-2 gap-x-qm-3 gap-y-qm-2 text-sm">
      {PALETTE_ORDER.map((key) => (
        <li key={key} className="flex items-center gap-2" data-testid={`legend-${key}`}>
          <span className={cx("inline-flex h-6 w-6 items-center justify-center rounded-md border", STYLE[key])}><StateIcon name={PALETTE[key].icon} className="h-3.5 w-3.5" /></span>
          <span className="text-qm-text">{PALETTE[key].label}</span>
          <span className="ml-auto font-bold tabular-nums" aria-label={`${counts[key]} ${PALETTE[key].label}`}>{counts[key]}</span>
        </li>
      ))}
    </ul>
  );
};

const MEANING = {
  ANSWERED: "You chose an answer.",
  OPENED: "You are looking at it, or opened it and left it empty.",
  SKIPPED: "You moved on without answering.",
  MARKED: "You flagged it to come back to; a green dot means it is also answered.",
  UNVISITED: "You have not reached it yet.",
};

/** The palette colours and what each means, for the instructions page (same colours and icons as the live palette). */
export const PaletteGuide = () => (
  <ul aria-label="How the palette works" className="space-y-qm-2 text-sm">
    {PALETTE_ORDER.map((key) => (
      <li key={key} className="flex items-center gap-qm-3" data-testid={`guide-${key}`}>
        <span className={cx("inline-flex h-7 w-7 shrink-0 items-center justify-center rounded-md border", STYLE[key])}><StateIcon name={PALETTE[key].icon} className="h-4 w-4" /></span>
        <span><strong className="text-qm-text">{PALETTE[key].label}</strong><span className="text-qm-muted-text">: {MEANING[key]}</span></span>
      </li>
    ))}
  </ul>
);

/**
 * One numbered button per question, coloured by state (see lib/examPalette). Click to jump.
 * `state` is the examReducer state; `review` shows every unanswered question red (the submit review screen).
 */
const QuestionPalette = ({ state, onJump, review = false, showLegend = true }) => (
  <div>
    <h2 className="mb-qm-3 text-base font-bold">Question palette</h2>
    <ol aria-label="Questions" className="grid grid-cols-5 gap-2 sm:grid-cols-6 lg:grid-cols-5 xl:grid-cols-6">
      {state.ids.map((id, i) => {
        const s = questionState(state, id, { review });
        const current = i === state.current && !review;
        return (
          <li key={id}>
            <button
              type="button"
              onClick={() => onJump(i)}
              aria-label={`Question ${i + 1}: ${stateLabel(state, id, { review })}`}
              aria-current={current ? "true" : undefined}
              data-state={s}
              className={cx(
                "relative flex h-11 w-full items-center justify-center rounded-lg border-2 font-heading text-sm font-bold transition duration-150 hover:scale-105",
                STYLE[s],
                current && "ring-2 ring-qm-primary ring-offset-2"
              )}
            >
              {i + 1}
              <span className="absolute -right-1 -top-1 flex h-4 w-4 items-center justify-center rounded-full bg-white text-slate-800 shadow ring-1 ring-slate-300"><StateIcon name={PALETTE[s].icon} className="h-2.5 w-2.5" /></span>
              {s === "MARKED" && isAnswered(state, id) && <span data-testid="answered-dot" aria-hidden="true" className="absolute -bottom-1 -right-1 h-3.5 w-3.5 rounded-full border-2 border-white bg-green-500" />}
            </button>
          </li>
        );
      })}
    </ol>
    {showLegend && <div className="mt-qm-4 border-t border-qm-border pt-qm-3"><PaletteLegend state={state} review={review} /></div>}
  </div>
);
export default QuestionPalette;
