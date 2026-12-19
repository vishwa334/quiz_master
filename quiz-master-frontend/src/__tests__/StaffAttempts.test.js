import React from "react";
import { Route, Routes, useLocation } from "react-router-dom";
import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import QuizAttemptsTab from "../components/attempts/QuizAttemptsTab";
import AttemptDetailPage from "../pages/quizzes/AttemptDetailPage";
import QuizSettingsTab from "../components/quiz/builder/QuizSettingsTab";
import attemptServices from "../services/attemptServices";
import { formFromQuiz, toQuizRequest } from "../lib/quizForm";
import { publishSummary, validateMarks } from "../lib/attemptRules";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/attemptServices");

const svc = attemptServices;
const student = (n, o = {}) => ({ userId: n, name: `Student ${n}`, username: `s${n}`, registrationNo: `R${n}`, ...o });
const item = (id, o = {}) => ({
  id, attemptNo: 1, student: student(id), status: "EVALUATED", submitReason: "MANUAL", startedAt: "2026-12-19T10:00:00Z", submittedAt: "2026-12-19T10:20:00Z",
  score: 6, maxScore: 10, pendingCount: 0, passed: true, integrityCount: 0, publishedAt: null, ...o,
});
const page = (items, nextCursor = null) => ({ items, nextCursor });
const Where = () => { const l = useLocation(); return <div data-testid="where">{l.pathname + l.search}</div>; };

const detail = (o = {}) => ({
  id: 9, quizId: 5, quizTitle: "Mixed Quiz", attemptNo: 1, student: student(3), status: "SUBMITTED", submitReason: "MANUAL", startedAt: "2026-12-19T10:00:00Z",
  deadlineAt: "2026-12-19T11:00:00Z", submittedAt: "2026-12-19T10:20:00Z", evaluatedAt: null, publishedAt: null, score: 2, maxScore: 12, passed: null,
  correctCount: 1, incorrectCount: 0, attemptedCount: 2, unattemptedCount: 0, pendingCount: 1, timeTakenSeconds: 1200, negativeMarking: false,
  answers: [
    { questionId: 1, position: 1, type: "SINGLE_CHOICE", text: "Capital of France?", imageUrl: null, marks: 2, negativeMarks: 0, explanation: null,
      options: [{ id: 11, text: "Paris", correct: true, selected: true }, { id: 12, text: "Rome", correct: false, selected: false }], acceptedAnswers: [],
      selectedOptionIds: [11], textAnswer: null, markedForReview: false, visited: true, autoMarks: 2, awardedMarks: null, finalMarks: 2, correct: true, needsEvaluation: false, evaluatorComment: null },
    { questionId: 2, position: 2, type: "DESCRIPTIVE", text: "Explain photosynthesis", imageUrl: null, marks: 10, negativeMarks: 0, explanation: null, options: [], acceptedAnswers: [],
      selectedOptionIds: [], textAnswer: "Plants make food from light", markedForReview: false, visited: true, autoMarks: null, awardedMarks: null, finalMarks: 0, correct: null, needsEvaluation: true, evaluatorComment: null },
  ],
  eventCount: 2, integrityCount: 2, eventSummary: { TAB_HIDDEN: 1, TAB_VISIBLE: 1 },
  events: [{ type: "TAB_HIDDEN", occurredAt: "2026-12-19T10:05:00Z", details: null }, { type: "TAB_VISIBLE", occurredAt: "2026-12-19T10:05:30Z", details: null }], ...o,
});

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "TEACHER")], activeOrganisationId: 1 });
});

describe("Attempts tab", () => {
  const renderTab = () => renderAt(<><Where /><Routes><Route path="/manage/quizzes/5" element={<QuizAttemptsTab quizId={5} />} /><Route path="/manage/attempts/:id" element={<div>detail page</div>} /></Routes></>, "/manage/quizzes/5");

  test("lists attempts in a Grid and a Table with score, status and integrity count", async () => {
    svc.list.mockResolvedValue(page([item(1), item(2, { status: "SUBMITTED", pendingCount: 2, score: 3, passed: null, integrityCount: 4 })]));
    renderTab();
    expect(await screen.findByText("Student 1")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    const table = screen.getByRole("table");
    expect(within(table).getByText("6 / 10")).toBeInTheDocument();
    expect(within(table).getByText("2 to mark")).toBeInTheDocument();
    expect(within(table).getByText("4 warnings")).toBeInTheDocument();
    expect(within(table).getByText("Clean")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Grid" }));
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
    expect(screen.getByText("Student 2")).toBeInTheDocument();
  });

  test("filters call the API with the status and the search text, and 'Load more' follows the cursor", async () => {
    svc.list.mockImplementation(async (id, p) => (p.cursor ? page([item(3)]) : page([item(1)], 77)));
    renderTab();
    await screen.findByText("Student 1");
    fireEvent.click(screen.getByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Student 3")).toBeInTheDocument();
    expect(svc.list).toHaveBeenLastCalledWith(5, expect.objectContaining({ cursor: 77 }));
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "SUBMITTED" } });
    await waitFor(() => expect(svc.list).toHaveBeenLastCalledWith(5, expect.objectContaining({ status: "SUBMITTED", cursor: null })));
  });

  test("only evaluated attempts can be selected", async () => {
    svc.list.mockResolvedValue(page([item(1), item(2, { status: "SUBMITTED", pendingCount: 1 })]));
    renderTab();
    await screen.findByText("Student 1");
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    expect(screen.getByRole("checkbox", { name: "Select Student 2" })).toBeDisabled();
    expect(screen.getByRole("checkbox", { name: "Select Student 1" })).toBeEnabled();
  });

  test("Publish selected sends the ids after the confirm dialog", async () => {
    svc.list.mockResolvedValue(page([item(1), item(2)]));
    svc.publish.mockResolvedValue({ published: 2, skipped: [] });
    renderTab();
    await screen.findByText("Student 1");
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    expect(screen.getByRole("button", { name: "Publish selected (0)" })).toBeDisabled();
    fireEvent.click(screen.getByRole("checkbox", { name: "Select Student 1" }));
    fireEvent.click(screen.getByRole("checkbox", { name: "Select Student 2" }));
    fireEvent.click(screen.getByRole("button", { name: "Publish selected (2)" }));
    expect(svc.publish).not.toHaveBeenCalled();
    const dlg = screen.getByRole("dialog");
    expect(dlg).toHaveTextContent("2 students will see their score");
    await act(async () => { fireEvent.click(within(dlg).getByRole("button", { name: "Publish" })); });
    expect(svc.publish).toHaveBeenCalledWith(5, [1, 2]);
    expect(svc.list.mock.calls.length).toBeGreaterThan(1); // reloaded
  });

  test("Publish all evaluated sends no ids", async () => {
    svc.list.mockResolvedValue(page([item(1)]));
    svc.publish.mockResolvedValue({ published: 1, skipped: [] });
    renderTab();
    await screen.findByText("Student 1");
    fireEvent.click(screen.getByRole("button", { name: "Publish all evaluated" }));
    const dlg = screen.getByRole("dialog");
    await act(async () => { fireEvent.click(within(dlg).getByRole("button", { name: "Publish" })); });
    expect(svc.publish).toHaveBeenCalledWith(5, undefined);
  });

  test("the Open action goes to the marking page", async () => {
    svc.list.mockResolvedValue(page([item(1)]));
    renderTab();
    await screen.findByText("Student 1");
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    fireEvent.click(screen.getByRole("button", { name: "Actions for Student 1" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Open" }));
    expect(screen.getByTestId("where")).toHaveTextContent("/manage/attempts/1");
  });

  test("Live now lists who is taking the quiz and refreshes every 15 seconds", async () => {
    jest.useFakeTimers();
    try {
      svc.list.mockResolvedValue(page([]));
      svc.live.mockResolvedValue(page([{ id: 4, attemptNo: 1, student: student(4), startedAt: "2026-12-19T10:00:00Z", deadlineAt: "2026-12-19T11:00:00Z", secondsLeft: 1500, answeredCount: 3, questionCount: 10, lastActivityAt: "2026-12-19T10:20:00Z", integrityCount: 2 }]));
      renderTab();
      await act(async () => { fireEvent.click(screen.getByRole("tab", { name: "Live now" })); });
      expect(screen.getByText("Student 4")).toBeInTheDocument();
      expect(screen.getByText("3 of 10")).toBeInTheDocument();
      expect(screen.getByText("25:00")).toBeInTheDocument();
      expect(svc.live).toHaveBeenCalledTimes(1);
      await act(async () => { jest.advanceTimersByTime(15000); });
      expect(svc.live).toHaveBeenCalledTimes(2);
      await act(async () => { jest.advanceTimersByTime(15000); });
      expect(svc.live).toHaveBeenCalledTimes(3);
    } finally {
      jest.useRealTimers();
    }
  });
});

describe("marking page", () => {
  const renderPage = () => renderAt(<Routes><Route path="/manage/attempts/:id" element={<AttemptDetailPage />} /></Routes>, "/manage/attempts/9");

  test("shows each answer with the correct answer and automatic marks, plus the integrity timeline", async () => {
    svc.detail.mockResolvedValue(detail());
    renderPage();
    expect(await screen.findByText("Capital of France?")).toBeInTheDocument();
    expect(screen.getByText("Correct answer")).toBeInTheDocument();
    expect(screen.getByText("Automatic marks: 2.")).toBeInTheDocument();
    expect(screen.getByText("Plants make food from light")).toBeInTheDocument();
    expect(screen.getByText("1 written answer still to mark. The result can be published once all are marked.")).toBeInTheDocument();
    const timeline = screen.getByRole("region", { name: "Integrity timeline" });
    expect(within(timeline).getAllByText("Switched to another tab").length).toBeGreaterThan(0);
  });

  test("marks must be a number from 0 to the question's marks; nothing is sent until valid", async () => {
    svc.detail.mockResolvedValue(detail());
    renderPage();
    const form = await screen.findByRole("form", { name: "Marking for question 2" });
    const marks = within(form).getByLabelText("Marks (0 to 10)");
    fireEvent.click(within(form).getByRole("button", { name: "Save marks" }));
    expect(within(form).getByText("Enter the marks, from 0 to 10")).toBeInTheDocument();
    fireEvent.change(marks, { target: { value: "11" } });
    fireEvent.click(within(form).getByRole("button", { name: "Save marks" }));
    expect(within(form).getByText("Marks cannot be more than 10")).toBeInTheDocument();
    fireEvent.change(marks, { target: { value: "-1" } });
    fireEvent.click(within(form).getByRole("button", { name: "Save marks" }));
    expect(within(form).getByText("Use a number such as 3 or 2.5")).toBeInTheDocument();
    expect(svc.evaluate).not.toHaveBeenCalled();
  });

  test("saving valid marks and a comment calls the API and shows the updated score", async () => {
    svc.detail.mockResolvedValue(detail());
    const marked = detail({ status: "EVALUATED", pendingCount: 0, score: 9.5, passed: true });
    marked.answers[1] = { ...marked.answers[1], awardedMarks: 7.5, finalMarks: 7.5, needsEvaluation: false, evaluatorComment: "Good" };
    svc.evaluate.mockResolvedValue(marked);
    renderPage();
    const form = await screen.findByRole("form", { name: "Marking for question 2" });
    fireEvent.change(within(form).getByLabelText("Marks (0 to 10)"), { target: { value: "7.5" } });
    fireEvent.change(within(form).getByLabelText("Comment for the student (optional)"), { target: { value: "Good" } });
    await act(async () => { fireEvent.click(within(form).getByRole("button", { name: "Save marks" })); });
    expect(svc.evaluate).toHaveBeenCalledWith(9, 2, { awardedMarks: 7.5, comment: "Good" });
    expect(await screen.findByTestId("final-2")).toHaveTextContent("7.5 / 10");
    expect(screen.getByRole("button", { name: "Publish this result" })).toBeInTheDocument();
  });

  test("a published attempt is read-only", async () => {
    svc.detail.mockResolvedValue(detail({ status: "PUBLISHED", pendingCount: 0, publishedAt: "2026-12-19T12:00:00Z" }));
    renderPage();
    await screen.findByText("Capital of France?");
    expect(screen.queryByRole("button", { name: "Save marks" })).not.toBeInTheDocument();
    expect(screen.getByText(/can no longer be changed/)).toBeInTheDocument();
  });

  test("a server refusal on the marks is shown on the form", async () => {
    svc.detail.mockResolvedValue(detail());
    svc.evaluate.mockRejectedValue({ api: { message: "Marks must be between 0 and 10", fields: {}, status: 400 } });
    renderPage();
    const form = await screen.findByRole("form", { name: "Marking for question 2" });
    fireEvent.change(within(form).getByLabelText("Marks (0 to 10)"), { target: { value: "5" } });
    await act(async () => { fireEvent.click(within(form).getByRole("button", { name: "Save marks" })); });
    expect(within(form).getByRole("alert")).toHaveTextContent("Marks must be between 0 and 10");
  });
});

describe("rules and settings", () => {
  test("validateMarks", () => {
    expect(validateMarks("0", 5)).toBeNull();
    expect(validateMarks("5", 5)).toBeNull();
    expect(validateMarks("4.25", 5)).toBeNull();
    expect(validateMarks("5.01", 5)).toMatch(/more than 5/);
    expect(validateMarks("1.234", 5)).toMatch(/number/);
    expect(validateMarks("", 5)).toMatch(/Enter/);
    expect(validateMarks("abc", 5)).toMatch(/number/);
  });

  test("publishSummary names the skipped ones", () => {
    expect(publishSummary({ published: 1, skipped: [] })).toBe("1 result published.");
    expect(publishSummary({ published: 3, skipped: [{ attemptId: 4, reason: "NOT_EVALUATED" }] })).toBe("3 results published. 1 skipped (still has answers to mark).");
  });

  test("the 'Hold results until I publish' setting round-trips through the quiz form", () => {
    const f = formFromQuiz({ title: "Quiz one", holdResults: true });
    expect(f.holdResults).toBe(true);
    expect(toQuizRequest(f).holdResults).toBe(true);
    expect(toQuizRequest(formFromQuiz({ title: "Quiz one" })).holdResults).toBe(false);
    const set = jest.fn();
    renderAt(<QuizSettingsTab form={f} set={set} errors={{}} kind="COLLEGE" disabled={false} />);
    const box = screen.getByRole("checkbox", { name: /Hold results until I publish/ });
    expect(box).toBeChecked();
    fireEvent.click(box);
    expect(set).toHaveBeenCalledWith({ holdResults: false });
  });
});
