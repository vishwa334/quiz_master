import React from "react";
import { act, fireEvent, render, screen, within } from "@testing-library/react";
import { MemoryRouter } from "react-router-dom";
import AttemptExam from "../components/exam/AttemptExam";
import examServices from "../services/examServices";
import { setSession } from "../testUtils";

jest.mock("../services/examServices");

const NOW = () => new Date().toISOString();
const inMinutes = (m) => new Date(Date.now() + m * 60000).toISOString();

const question = (id, type, extra = {}) => ({
  id, type, text: `Text of question ${id}`, imageUrl: null, marks: 2, negativeMarks: 0, position: id,
  options: type === "SHORT_ANSWER" || type === "DESCRIPTIVE" ? [] : [{ id: id * 10 + 1, text: `Alpha ${id}` }, { id: id * 10 + 2, text: `Beta ${id}` }, { id: id * 10 + 3, text: `Gamma ${id}` }],
  answer: null, ...extra,
});
const attempt = (o = {}) => ({
  id: 55, quizId: 7, quizTitle: "Mixed Quiz", status: "IN_PROGRESS", resultState: "IN_PROGRESS", startedAt: NOW(), deadlineAt: inMinutes(10), serverNow: NOW(),
  durationMinutes: 10, negativeMarking: false, resumed: false, result: null,
  questions: [question(1, "SINGLE_CHOICE"), question(2, "MULTIPLE_CHOICE"), question(3, "SHORT_ANSWER"), question(4, "DESCRIPTIVE"), question(5, "TRUE_FALSE")],
  ...o,
});

const renderExam = () => render(<MemoryRouter><AttemptExam quizId="7" quizTitle="Mixed Quiz" /></MemoryRouter>);
const begin = async () => {
  renderExam();
  await act(async () => { fireEvent.click(screen.getByRole("button", { name: /Start exam|Resume exam/ })); });
};
const advance = async (ms) => { await act(async () => { jest.advanceTimersByTime(ms); }); };
/** What was last saved for a question, whether it went alone or in a batch. */
const lastSaved = (qid) => {
  const singles = examServices.saveAnswer.mock.calls.filter((c) => c[1] === qid).map((c) => c[2]);
  const batches = examServices.saveAnswers.mock.calls.flatMap((c) => c[1]).filter((a) => a.questionId === qid);
  return [...singles, ...batches].pop();
};
const stateOf = (n) => screen.getByRole("button", { name: new RegExp(`^Question ${n}:`) }).getAttribute("data-state");

beforeEach(() => {
  jest.useFakeTimers();
  jest.resetAllMocks();
  localStorage.clear();
  sessionStorage.clear();
  setSession({ roles: ["USER"] });
  examServices.saveAnswer.mockResolvedValue({ saved: 1, savedAt: NOW(), serverNow: NOW(), deadlineAt: inMinutes(10) });
  examServices.saveAnswers.mockResolvedValue({ saved: 2, savedAt: NOW(), serverNow: NOW(), deadlineAt: inMinutes(10) });
  examServices.sendEvents.mockResolvedValue(undefined);
  examServices.getAttempt.mockResolvedValue(attempt({ status: "SUBMITTED", resultState: "AWAITING_EVALUATION" }));
});
afterEach(() => jest.useRealTimers());

describe("starting", () => {
  test("the gate comes first; starting calls the API and shows the question, the timer and the watermark with the student and attempt id", async () => {
    examServices.startAttempt.mockResolvedValue(attempt());
    renderExam();
    expect(examServices.startAttempt).not.toHaveBeenCalled();
    expect(screen.getByRole("heading", { name: /Ready to begin/ })).toBeInTheDocument();
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Start exam" })); });
    expect(examServices.startAttempt).toHaveBeenCalledWith("7");
    expect(screen.getByText("Text of question 1")).toBeInTheDocument();
    expect(screen.getByRole("timer")).toHaveTextContent("10:00");
    expect(screen.getByTestId("exam-watermark")).toHaveTextContent("#55");
    expect(screen.getByTestId("exam-watermark")).toHaveTextContent("Asha Rao");
  });

  test("a full-screen request that never answers does not hold the exam back (starts after 1.5 s)", async () => {
    jest.useFakeTimers();
    const el = document.documentElement;
    el.requestFullscreen = jest.fn(() => new Promise(() => {}));
    try {
      examServices.startAttempt.mockResolvedValue(attempt());
      renderExam();
      await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Enter full screen to begin" })); });
      expect(el.requestFullscreen).toHaveBeenCalled();
      expect(examServices.startAttempt).not.toHaveBeenCalled();
      await act(async () => { jest.advanceTimersByTime(1600); });
      expect(examServices.startAttempt).toHaveBeenCalledWith("7");
    } finally {
      delete el.requestFullscreen;
      jest.useRealTimers();
    }
  });

  test("a refusal from the server is shown with a way back", async () => {
    examServices.startAttempt.mockRejectedValue({ api: { code: "ATTEMPTS_EXHAUSTED", message: "x", status: 409 } });
    await begin();
    expect(screen.getByRole("alert")).toHaveTextContent("used all your attempts");
    expect(screen.getByRole("link", { name: "Back to my exams" }) || screen.getByText("Back to my exams")).toBeTruthy();
  });
});

describe("answer types", () => {
  beforeEach(() => examServices.startAttempt.mockResolvedValue(attempt()));
  const next = () => fireEvent.click(screen.getByRole("button", { name: "Save & next" }));

  test("single choice: a radio; choosing saves the option after 600 ms", async () => {
    await begin();
    fireEvent.click(screen.getByRole("radio", { name: /Beta 1/ }));
    expect(screen.getByTestId("save-status")).toHaveTextContent("Saving");
    expect(examServices.saveAnswer).not.toHaveBeenCalled();
    await advance(650);
    expect(examServices.saveAnswer).toHaveBeenCalledWith(55, 1, expect.objectContaining({ selectedOptionIds: [12], textAnswer: null, visited: true }));
    expect(screen.getByTestId("save-status")).toHaveTextContent("Saved");
    expect(stateOf(1)).toBe("ANSWERED");
  });

  test("multiple choice: checkboxes, several can be chosen and unchosen", async () => {
    await begin();
    next();
    expect(screen.getByText("More than one answer")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("checkbox", { name: /Alpha 2/ }));
    fireEvent.click(screen.getByRole("checkbox", { name: /Gamma 2/ }));
    expect(screen.getByRole("checkbox", { name: /Alpha 2/ })).toHaveAttribute("aria-checked", "true");
    expect(screen.getByRole("checkbox", { name: /Beta 2/ })).toHaveAttribute("aria-checked", "false");
    await advance(650);
    expect(examServices.saveAnswer).toHaveBeenLastCalledWith(55, 2, expect.objectContaining({ selectedOptionIds: [21, 23] }));
    fireEvent.click(screen.getByRole("checkbox", { name: /Alpha 2/ }));
    fireEvent.click(screen.getByRole("checkbox", { name: /Gamma 2/ }));
    await advance(650);
    expect(examServices.saveAnswer).toHaveBeenLastCalledWith(55, 2, expect.objectContaining({ selectedOptionIds: [] }));
    expect(stateOf(2)).not.toBe("ANSWERED");
  });

  test("short answer: a text input, blank spaces do not count as answered", async () => {
    await begin();
    next(); next();
    const input = screen.getByRole("textbox", { name: "Your answer" });
    fireEvent.change(input, { target: { value: "   " } });
    expect(stateOf(3)).not.toBe("ANSWERED");
    fireEvent.change(input, { target: { value: "Paris" } });
    expect(stateOf(3)).toBe("ANSWERED");
    await advance(650);
    expect(lastSaved(3)).toEqual(expect.objectContaining({ textAnswer: "Paris", selectedOptionIds: [] }));
  });

  test("descriptive: a textarea with a character count", async () => {
    await begin();
    next(); next(); next();
    const box = screen.getByRole("textbox", { name: "Your answer" });
    expect(box.tagName).toBe("TEXTAREA");
    expect(screen.getByText("0 / 10000 characters")).toBeInTheDocument();
    fireEvent.change(box, { target: { value: "Photosynthesis is" } });
    expect(screen.getByText("17 / 10000 characters")).toBeInTheDocument();
    await advance(650);
    expect(lastSaved(4)).toEqual(expect.objectContaining({ textAnswer: "Photosynthesis is" }));
  });

  test("true / false is a radio group", async () => {
    await begin();
    next(); next(); next(); next();
    expect(screen.getAllByRole("radio")).toHaveLength(3);
    expect(screen.getByText("Choose True or False.")).toBeInTheDocument();
  });
});

describe("autosave", () => {
  beforeEach(() => examServices.startAttempt.mockResolvedValue(attempt()));

  test("a failed save shows Offline, keeps the answer queued (also in sessionStorage) and retries until it works", async () => {
    examServices.saveAnswer.mockRejectedValueOnce({ api: { status: 0, message: "Cannot reach the server" } });
    await begin();
    fireEvent.click(screen.getByRole("radio", { name: /Alpha 1/ }));
    await advance(650);
    expect(screen.getByTestId("save-status")).toHaveTextContent("Offline - will retry");
    expect(JSON.parse(sessionStorage.getItem("qm.exam.queue.55"))["1"].payload.selectedOptionIds).toEqual([11]);
    await advance(1100); // first retry wait is 1 s
    expect(examServices.saveAnswer).toHaveBeenCalledTimes(2);
    expect(screen.getByTestId("save-status")).toHaveTextContent("Saved");
    expect(sessionStorage.getItem("qm.exam.queue.55")).toBeNull();
  });

  test("answers given while offline go out together in one batch when the connection is back", async () => {
    examServices.saveAnswer.mockRejectedValue({ api: { status: 0 } });
    examServices.saveAnswers.mockRejectedValueOnce({ api: { status: 0 } });
    await begin();
    fireEvent.click(screen.getByRole("radio", { name: /Alpha 1/ }));
    await advance(650);
    fireEvent.click(screen.getByRole("button", { name: "Save & next" }));
    fireEvent.click(screen.getByRole("checkbox", { name: /Beta 2/ }));
    await advance(650);
    expect(screen.getByTestId("save-status")).toHaveTextContent("Offline");
    await act(async () => { window.dispatchEvent(new Event("online")); });
    expect(examServices.saveAnswers).toHaveBeenCalledTimes(2); // the first try failed, the second went through
    const sent = examServices.saveAnswers.mock.calls[1][1];
    expect(sent.map((a) => a.questionId).sort()).toEqual([1, 2]);
    expect(screen.getByTestId("save-status")).toHaveTextContent("Saved");
  });

  test("answers kept in sessionStorage from before a reload are sent first", async () => {
    sessionStorage.setItem("qm.exam.queue.55", JSON.stringify({ 1: { seq: 1, payload: { selectedOptionIds: [13], textAnswer: null, markedForReview: false, visited: true } } }));
    await begin();
    await advance(650);
    expect(examServices.saveAnswer).toHaveBeenCalledWith(55, 1, expect.objectContaining({ selectedOptionIds: [13] }));
  });
});

describe("resume", () => {
  test("saved answers, marks, the palette and the position come back", async () => {
    sessionStorage.setItem("qm.exam.pos.55", "2");
    const qs = [
      question(1, "SINGLE_CHOICE", { answer: { selectedOptionIds: [12], textAnswer: null, markedForReview: false, visited: true } }),
      question(2, "MULTIPLE_CHOICE", { answer: { selectedOptionIds: [], textAnswer: null, markedForReview: true, visited: true } }),
      question(3, "SHORT_ANSWER", { answer: { selectedOptionIds: [], textAnswer: "Paris", markedForReview: false, visited: true } }),
      question(4, "DESCRIPTIVE", { answer: { selectedOptionIds: [], textAnswer: "", markedForReview: false, visited: true } }),
      question(5, "TRUE_FALSE"),
    ];
    examServices.startAttempt.mockResolvedValue(attempt({ resumed: true, questions: qs }));
    await begin();
    expect(screen.getByText("Question 3 of 5")).toBeInTheDocument();
    expect(screen.getByRole("textbox", { name: "Your answer" })).toHaveValue("Paris");
    expect(stateOf(1)).toBe("ANSWERED");
    expect(stateOf(2)).toBe("MARKED");
    expect(stateOf(3)).toBe("ANSWERED");
    expect(stateOf(4)).toBe("SKIPPED"); // opened earlier, left empty
    expect(stateOf(5)).toBe("UNVISITED");
    expect(screen.getByText("2 of 5 answered")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /^Question 1:/ }));
    expect(screen.getByRole("radio", { name: /Beta 1/ })).toHaveAttribute("aria-checked", "true");
    // nothing is re-sent just because the window restored
    await advance(1000);
    expect(examServices.saveAnswer).not.toHaveBeenCalledWith(55, 3, expect.anything());
  });
});

describe("timer", () => {
  test("counts from the server deadline, corrected by the server's clock, not this device's", async () => {
    // this device's clock is an hour behind the server's
    const serverNow = new Date(Date.now() + 3600 * 1000);
    examServices.startAttempt.mockResolvedValue(attempt({ serverNow: serverNow.toISOString(), deadlineAt: new Date(serverNow.getTime() + 125 * 1000).toISOString() }));
    await begin();
    expect(screen.getByRole("timer")).toHaveTextContent("02:05");
    await advance(5000);
    expect(screen.getByRole("timer")).toHaveTextContent("02:00");
  });

  test("the time reaching zero submits the attempt", async () => {
    examServices.startAttempt.mockResolvedValue(attempt({ deadlineAt: new Date(Date.now() + 3000).toISOString() }));
    examServices.submitAttempt.mockResolvedValue(attempt({ status: "SUBMITTED", resultState: "AWAITING_EVALUATION" }));
    await begin();
    await advance(3500);
    await advance(200);
    expect(examServices.submitAttempt).toHaveBeenCalledWith(55);
  });
});

describe("submit and result", () => {
  const submitFlow = async (view) => {
    examServices.startAttempt.mockResolvedValue(attempt());
    examServices.submitAttempt.mockResolvedValue(view);
    await begin();
    fireEvent.click(screen.getByRole("button", { name: "Finish and review" }));
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Submit quiz" })); });
    await advance(100);
  };

  test("with written answers the student sees Awaiting evaluation and no score", async () => {
    await submitFlow(attempt({ status: "SUBMITTED", resultState: "AWAITING_EVALUATION", questions: [] }));
    expect(screen.getByText("Awaiting evaluation")).toBeInTheDocument();
    expect(screen.queryByTestId("final-score")).not.toBeInTheDocument();
  });

  test("a held result says Results held", async () => {
    await submitFlow(attempt({ status: "EVALUATED", resultState: "RESULTS_HELD", questions: [] }));
    expect(screen.getByText("Results held")).toBeInTheDocument();
  });

  test("a published result shows the score and Pass", async () => {
    await submitFlow(attempt({ status: "PUBLISHED", resultState: "PUBLISHED", questions: [], result: { score: 7.5, maxScore: 10, passed: true, correct: 4, incorrect: 1, attempted: 5, unattempted: 0, timeTakenSeconds: 120 } }));
    expect(screen.getByTestId("final-score")).toHaveTextContent("7.5 / 10");
    expect(screen.getByText("Pass")).toBeInTheDocument();
  });

  test("a failed submit shows the error on the review screen and can be retried (never blocked by a failing save)", async () => {
    examServices.startAttempt.mockResolvedValue(attempt());
    examServices.saveAnswer.mockRejectedValue({ api: { status: 0 } });
    examServices.submitAttempt.mockRejectedValueOnce({ api: { message: "Cannot reach the server." } }).mockResolvedValueOnce(attempt({ status: "SUBMITTED", resultState: "AWAITING_EVALUATION", questions: [] }));
    await begin();
    fireEvent.click(screen.getByRole("radio", { name: /Alpha 1/ }));
    fireEvent.click(screen.getByRole("button", { name: "Finish and review" }));
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Submit quiz" })); });
    await advance(5000);
    expect(screen.getByRole("alert")).toHaveTextContent("Cannot reach the server.");
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Submit quiz" })); });
    await advance(5000);
    expect(screen.getByText("Awaiting evaluation")).toBeInTheDocument();
  });
});

test("a closed attempt (409) loads its result instead of the questions", async () => {
  examServices.startAttempt.mockResolvedValue(attempt());
  examServices.saveAnswer.mockRejectedValue({ api: { status: 409, code: "ATTEMPT_CLOSED", message: "closed" } });
  await begin();
  fireEvent.click(screen.getByRole("radio", { name: /Alpha 1/ }));
  await advance(700);
  await advance(100);
  expect(examServices.getAttempt).toHaveBeenCalledWith(55);
  expect(screen.getByText("Awaiting evaluation")).toBeInTheDocument();
});

test("the palette keeps the Phase 6 colours: opened yellow, passed red, answered green, marked purple with a dot", async () => {
  examServices.startAttempt.mockResolvedValue(attempt());
  await begin();
  expect(stateOf(1)).toBe("OPENED");
  fireEvent.click(screen.getByRole("button", { name: "Save & next" }));
  expect(stateOf(1)).toBe("SKIPPED");
  fireEvent.click(screen.getByRole("checkbox", { name: /Beta 2/ }));
  fireEvent.click(screen.getByRole("button", { name: "Mark for review" }));
  expect(stateOf(2)).toBe("MARKED");
  expect(within(screen.getByRole("list", { name: "Questions" })).getByTestId("answered-dot")).toBeInTheDocument();
});
