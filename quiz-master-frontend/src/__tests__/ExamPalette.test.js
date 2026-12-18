import { answerSheet, examReducer, initialExam, paletteCounts, questionState } from "../lib/examPalette";

const run = (state, ...actions) => actions.reduce((s, a) => examReducer(s, a), state);
const start = () => initialExam([11, 12, 13, 14]);

test("the first question starts opened (yellow), the others grey", () => {
  const s = start();
  expect(questionState(s, 11)).toBe("OPENED");
  expect(questionState(s, 12)).toBe("UNVISITED");
});

test("visiting a question makes it yellow", () => {
  const s = run(start(), { type: "NEXT" });
  expect(questionState(s, 12)).toBe("OPENED");
  expect(s.current).toBe(1);
});

test("moving on from an unanswered question makes it red", () => {
  const s = run(start(), { type: "NEXT" });
  expect(questionState(s, 11)).toBe("SKIPPED");
});

test("answering makes it green and leaving keeps it green", () => {
  const s = run(start(), { type: "ANSWER", value: "option2" }, { type: "NEXT" });
  expect(questionState(s, 11)).toBe("ANSWERED");
});

test("answering a question that was passed (red) turns it green", () => {
  const s = run(start(), { type: "NEXT" }, { type: "PREV" }, { type: "ANSWER", value: "option1" });
  expect(questionState(s, 11)).toBe("ANSWERED");
});

test("clearing an answer gives yellow again, and red once the student moves on", () => {
  let s = run(start(), { type: "ANSWER", value: "option1" }, { type: "CLEAR" });
  expect(questionState(s, 11)).toBe("OPENED");
  s = run(s, { type: "NEXT" });
  expect(questionState(s, 11)).toBe("SKIPPED");
});

test("marking for review makes it purple, whether or not it is answered; the answer stays counted", () => {
  let s = run(start(), { type: "TOGGLE_MARK" });
  expect(questionState(s, 11)).toBe("MARKED");
  s = run(s, { type: "ANSWER", value: "option3" });
  expect(questionState(s, 11)).toBe("MARKED");
  const c = paletteCounts(s);
  expect(c.MARKED).toBe(1);
  expect(c.markedAnswered).toBe(1);
  expect(c.answeredTotal).toBe(1);
  s = run(s, { type: "TOGGLE_MARK" });
  expect(questionState(s, 11)).toBe("ANSWERED");
});

test("jumping goes straight to a question and marks the one left behind", () => {
  const s = run(start(), { type: "GO", index: 3 });
  expect(s.current).toBe(3);
  expect(questionState(s, 14)).toBe("OPENED");
  expect(questionState(s, 11)).toBe("SKIPPED");
  expect(questionState(s, 12)).toBe("UNVISITED");
});

test("previous at the first question and next at the last do nothing", () => {
  expect(run(start(), { type: "PREV" }).current).toBe(0);
  expect(run(start(), { type: "GO", index: 3 }, { type: "NEXT" }).current).toBe(3);
});

test("at the review screen every unanswered question is red, answered stay green, marked stay purple", () => {
  const s = run(start(), { type: "ANSWER", value: "option1" }, { type: "NEXT" }, { type: "TOGGLE_MARK" });
  const review = { review: true };
  expect(questionState(s, 11, review)).toBe("ANSWERED");
  expect(questionState(s, 12, review)).toBe("MARKED");
  expect(questionState(s, 13, review)).toBe("SKIPPED");
  expect(questionState(s, 14, review)).toBe("SKIPPED");
  expect(paletteCounts(s, review)).toMatchObject({ ANSWERED: 1, MARKED: 1, SKIPPED: 2, UNVISITED: 0, total: 4 });
});

test("the answer sheet has only answered questions, in the old option1..4 format", () => {
  const s = run(start(), { type: "ANSWER", value: "option2" }, { type: "NEXT" }, { type: "NEXT" }, { type: "ANSWER", value: "option4" });
  expect(answerSheet(s)).toEqual({ 11: "option2", 13: "option4" });
});
