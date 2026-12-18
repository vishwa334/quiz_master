import React from "react";
import { act, fireEvent, render, screen, within } from "@testing-library/react";
import ExamWindow from "../components/exam/ExamWindow";
import ExamTimer from "../components/exam/ExamTimer";
import { toExamQuestion } from "../components/exam/legacyQuestion";

const legacy = (n) => ({ quesId: n, content: `Question text ${n}`, option1: "Alpha", option2: "Beta", option3: "Gamma", option4: "Delta" });
const QUESTIONS = [1, 2, 3, 4].map((n) => toExamQuestion(legacy(n)));

const setup = (props = {}) => {
  const onSubmit = jest.fn().mockResolvedValue({ totalObtainedMarks: 5 });
  render(<ExamWindow title="Algebra Basics" questions={QUESTIONS} durationSeconds={600} onSubmit={onSubmit} {...props} />);
  return onSubmit;
};
const stateOf = (n) => screen.getByRole("button", { name: new RegExp(`^Question ${n}:`) }).getAttribute("data-state");

beforeEach(() => jest.useFakeTimers());
afterEach(() => jest.useRealTimers());

test("shows title, timer, progress, the first question and a palette with one button per question", () => {
  setup();
  expect(screen.getByRole("heading", { name: "Algebra Basics" })).toBeInTheDocument();
  expect(screen.getByRole("timer")).toHaveTextContent("10:00");
  expect(screen.getByText("0 of 4 answered")).toBeInTheDocument();
  expect(screen.getByText("Question text 1")).toBeInTheDocument();
  expect(within(screen.getByRole("list", { name: "Questions" })).getAllByRole("button")).toHaveLength(4);
});

test("palette follows the student: visit yellow, move on red, answer green, review flag purple with a green dot", () => {
  setup();
  expect(stateOf(1)).toBe("OPENED");
  expect(stateOf(2)).toBe("UNVISITED");
  fireEvent.click(screen.getByRole("button", { name: "Save & next" }));
  expect(stateOf(1)).toBe("SKIPPED");
  expect(stateOf(2)).toBe("OPENED");
  fireEvent.click(screen.getByRole("radio", { name: /Beta/ }));
  expect(stateOf(2)).toBe("ANSWERED");
  expect(screen.getByText("1 of 4 answered")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Mark for review" }));
  expect(stateOf(2)).toBe("MARKED");
  expect(screen.getByTestId("answered-dot")).toBeInTheDocument();
  expect(screen.getByTestId("legend-MARKED")).toHaveTextContent("1");
  expect(screen.getByTestId("legend-ANSWERED")).toHaveTextContent("0");
});

test("every state also has a text label (not colour only)", () => {
  setup();
  expect(screen.getByRole("button", { name: "Question 1: Opened, not answered" })).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Question 3: Not opened yet" })).toBeInTheDocument();
});

test("clicking a palette number jumps to that question", () => {
  setup();
  fireEvent.click(screen.getByRole("button", { name: /^Question 3:/ }));
  expect(screen.getByText("Question text 3")).toBeInTheDocument();
});

test("keyboard: number keys answer, N and P move", () => {
  setup();
  fireEvent.keyDown(document, { key: "3" });
  expect(screen.getByRole("radio", { name: /Gamma/ })).toHaveAttribute("aria-checked", "true");
  fireEvent.keyDown(document, { key: "n" });
  expect(screen.getByText("Question text 2")).toBeInTheDocument();
  fireEvent.keyDown(document, { key: "p" });
  expect(screen.getByText("Question text 1")).toBeInTheDocument();
});

test("clear answer removes the answer", () => {
  setup();
  fireEvent.click(screen.getByRole("radio", { name: /Alpha/ }));
  fireEvent.click(screen.getByRole("button", { name: "Clear answer" }));
  expect(screen.getByRole("radio", { name: /Alpha/ })).toHaveAttribute("aria-checked", "false");
  expect(screen.getByText("0 of 4 answered")).toBeInTheDocument();
});

test("review screen: counts per state, unanswered shown red, Go back and Submit", async () => {
  const onSubmit = setup();
  fireEvent.click(screen.getByRole("radio", { name: /Alpha/ }));      // q1 answered
  fireEvent.click(screen.getByRole("button", { name: "Save & next" }));
  fireEvent.click(screen.getByRole("button", { name: "Mark for review" })); // q2 marked, unanswered
  fireEvent.click(screen.getByRole("button", { name: "Finish and review" }));
  expect(screen.getByRole("heading", { name: "Review your answers" })).toBeInTheDocument();
  expect(screen.getByTestId("review-ANSWERED")).toHaveTextContent("1");
  expect(screen.getByTestId("review-MARKED")).toHaveTextContent("1");
  expect(screen.getByTestId("review-SKIPPED")).toHaveTextContent("2");
  expect(screen.getByTestId("review-UNVISITED")).toHaveTextContent("0");
  expect(screen.getByText(/3 questions are still unanswered/)).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Go back" }));
  expect(screen.getByText("Question text 2")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Finish and review" }));
  await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Submit quiz" })); });
  expect(onSubmit).toHaveBeenCalledWith({ 1: "option1" });
  expect(await screen.findByText("Quiz submitted")).toBeInTheDocument();
});

test("timer turns amber under 5 minutes and red under 1 minute", () => {
  const { rerender } = render(<ExamTimer seconds={400} />);
  expect(screen.getByRole("timer")).toHaveAttribute("data-tone", "normal");
  rerender(<ExamTimer seconds={299} />);
  expect(screen.getByRole("timer")).toHaveAttribute("data-tone", "warn");
  rerender(<ExamTimer seconds={59} />);
  expect(screen.getByRole("timer")).toHaveAttribute("data-tone", "danger");
  expect(screen.getByRole("timer")).toHaveTextContent("00:59");
});

test("auto-submits exactly once when the time reaches 0, with the answers so far", async () => {
  const onSubmit = setup({ durationSeconds: 3 });
  fireEvent.click(screen.getByRole("radio", { name: /Delta/ }));
  await act(async () => { jest.advanceTimersByTime(2000); });
  expect(onSubmit).not.toHaveBeenCalled();
  await act(async () => { jest.advanceTimersByTime(1500); });
  expect(onSubmit).toHaveBeenCalledTimes(1);
  expect(onSubmit).toHaveBeenCalledWith({ 1: "option4" });
  await act(async () => { jest.advanceTimersByTime(5000); });
  expect(onSubmit).toHaveBeenCalledTimes(1);
});

test("a failed submit keeps the student on the review screen with the error and lets them retry", async () => {
  const onSubmit = jest.fn().mockRejectedValueOnce({ api: { message: "Cannot reach the server." } }).mockResolvedValue({});
  render(<ExamWindow title="T" questions={QUESTIONS} durationSeconds={600} onSubmit={onSubmit} />);
  fireEvent.click(screen.getByRole("button", { name: "Finish and review" }));
  await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Submit quiz" })); });
  expect(screen.getByRole("alert")).toHaveTextContent("Cannot reach the server.");
  await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Submit quiz" })); });
  expect(onSubmit).toHaveBeenCalledTimes(2);
  expect(await screen.findByText("Quiz submitted")).toBeInTheDocument();
});
