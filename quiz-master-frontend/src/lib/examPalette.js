// Question palette state machine for the exam window (PHASE6_SPEC section 7). Pure reducer, no React.
//
// Per question: opened (visited), answered (has an answer), marked (flagged for review), passed (the student moved away while it was unanswered).
// Display state, strongest first:
//   MARKED    purple (with a green dot when also answered)
//   ANSWERED  green
//   SKIPPED   red     moved past it without an answer
//   OPENED    yellow  opened, not answered yet (the current question while unanswered)
//   UNVISITED grey
// At the review screen every question that is still unanswered shows red (reviewState).

export const PALETTE = {
  ANSWERED: { key: "ANSWERED", label: "Answered", short: "Ans", icon: "check" },
  OPENED: { key: "OPENED", label: "Opened, not answered", short: "Open", icon: "dot" },
  SKIPPED: { key: "SKIPPED", label: "Not answered", short: "Skipped", icon: "cross" },
  MARKED: { key: "MARKED", label: "Marked for review", short: "Review", icon: "flag" },
  UNVISITED: { key: "UNVISITED", label: "Not opened yet", short: "New", icon: "ring" },
};
export const PALETTE_ORDER = ["ANSWERED", "OPENED", "SKIPPED", "MARKED", "UNVISITED"];

/** An answer counts when it is a chosen option, a non-empty selection, or non-blank text. */
const hasAnswer = (v) => {
  if (v === undefined || v === null) return false;
  if (Array.isArray(v)) return v.length > 0;
  if (typeof v === "string") return v.trim() !== "";
  return true;
};

/**
 * ids: ordered question ids. The first question starts opened.
 * `restore` (resume): {answers, marked, opened, current}; a question that was opened but is unanswered (and is not the one
 * the student is on) shows as passed (red), exactly as it did before the page was closed.
 */
export const initialExam = (ids, restore) => {
  const list = ids || [];
  const base = {
    ids: list,
    current: 0,
    answers: {},
    marked: {},
    opened: list.length ? { [list[0]]: true } : {},
    passed: {},
  };
  if (!restore) return base;
  const current = Math.max(0, Math.min(list.length - 1, restore.current || 0));
  const answers = { ...(restore.answers || {}) };
  Object.keys(answers).forEach((k) => { if (!hasAnswer(answers[k])) delete answers[k]; });
  const opened = { ...(restore.opened || {}), ...(list.length ? { [list[current]]: true } : {}) };
  const passed = {};
  list.forEach((id, i) => { if (opened[id] && i !== current && !hasAnswer(answers[id])) passed[id] = true; });
  return { ...base, current, answers, marked: { ...(restore.marked || {}) }, opened, passed };
};

/** Leaving `from` for another question: an unanswered one becomes "passed" (red). */
const leave = (state, from, to) => {
  if (from === to) return state;
  const id = state.ids[from];
  const passed = hasAnswer(state.answers[id]) ? state.passed : { ...state.passed, [id]: true };
  const target = state.ids[to];
  return { ...state, current: to, passed, opened: { ...state.opened, [target]: true } };
};

export const examReducer = (state, action) => {
  const last = state.ids.length - 1;
  switch (action.type) {
    case "GO": {
      const to = Math.max(0, Math.min(last, action.index));
      return leave(state, state.current, to);
    }
    case "NEXT":
      return state.current >= last ? state : leave(state, state.current, state.current + 1);
    case "PREV":
      return state.current <= 0 ? state : leave(state, state.current, state.current - 1);
    case "ANSWER": {
      const id = state.ids[state.current];
      const passed = { ...state.passed };
      delete passed[id];
      return { ...state, answers: { ...state.answers, [id]: action.value }, passed };
    }
    case "ANSWER_TEXT": {
      // typing: a blank text is "no answer"; the question stays opened (yellow) rather than passed
      const id = state.ids[state.current];
      const answers = { ...state.answers };
      if (typeof action.value === "string") answers[id] = action.value; // raw text kept, so the box never loses a space
      else delete answers[id];
      const passed = { ...state.passed };
      if (hasAnswer(action.value)) delete passed[id];
      return { ...state, answers, passed };
    }
    case "TOGGLE_OPTION": {
      const id = state.ids[state.current];
      const now = Array.isArray(state.answers[id]) ? state.answers[id] : [];
      const next = now.includes(action.value) ? now.filter((v) => v !== action.value) : [...now, action.value];
      const answers = { ...state.answers };
      const passed = { ...state.passed };
      if (next.length) { answers[id] = next; delete passed[id]; } else delete answers[id];
      return { ...state, answers, passed };
    }
    case "CLEAR": {
      const id = state.ids[state.current];
      const answers = { ...state.answers };
      delete answers[id];
      return { ...state, answers };
    }
    case "TOGGLE_MARK": {
      const id = state.ids[state.current];
      const marked = { ...state.marked };
      if (marked[id]) delete marked[id];
      else marked[id] = true;
      return { ...state, marked };
    }
    default:
      return state;
  }
};

/** Display state of one question. `review` = the submit review screen (every unanswered one is red). */
export const questionState = (state, id, { review = false } = {}) => {
  const answered = hasAnswer(state.answers[id]);
  if (state.marked[id]) return "MARKED";
  if (answered) return "ANSWERED";
  if (review) return "SKIPPED";
  if (state.passed[id]) return "SKIPPED";
  if (state.opened[id]) return "OPENED";
  return "UNVISITED";
};

export const isAnswered = (state, id) => hasAnswer(state.answers[id]);

/** Counts per display state; MARKED questions that are answered are counted in `markedAnswered` too. */
export const paletteCounts = (state, opts) => {
  const counts = { ANSWERED: 0, OPENED: 0, SKIPPED: 0, MARKED: 0, UNVISITED: 0, markedAnswered: 0, answeredTotal: 0, total: state.ids.length };
  state.ids.forEach((id) => {
    counts[questionState(state, id, opts)] += 1;
    if (hasAnswer(state.answers[id])) counts.answeredTotal += 1;
    if (state.marked[id] && hasAnswer(state.answers[id])) counts.markedAnswered += 1;
  });
  return counts;
};

/** The answer sheet the legacy submit endpoint expects: {quesId: "option1".."option4"}. */
export const answerSheet = (state) => {
  const sheet = {};
  state.ids.forEach((id) => {
    if (hasAnswer(state.answers[id])) sheet[id] = state.answers[id];
  });
  return sheet;
};
