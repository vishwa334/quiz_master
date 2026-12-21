import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Route, Routes, useLocation } from "react-router-dom";
import UserQuizManualPage from "../pages/users/UserQuizManualPage";
import DataTable from "../components/ui/DataTable";
import ExamShell from "../components/exam/ExamShell";
import { quizFigures } from "../components/ui/QuizCard";
import { startBlock } from "../lib/quizStart";
import examServices from "../services/examServices";
import { renderAt, setSession } from "../testUtils";

jest.mock("../services/examServices");

const quiz = (o = {}) => ({
  quizId: 7, title: "Algebra Basics", description: "Warm up", isActive: true, numOfQuestions: 5, category: { catId: 1, title: "Maths" },
  maxMarks: 10, durationMinutes: 20, instructions: "Use only a pen.\nNo calculators.", maxAttempts: 3, passMarks: 4, attemptsUsed: 1, ...o,
});
const Where = () => { const l = useLocation(); return <div data-testid="where">{l.pathname + l.search}</div>; };
const renderPage = () => renderAt(<><Where /><Routes><Route path="/quizManual" element={<UserQuizManualPage />} /><Route path="/questions/" element={<div>exam</div>} /></Routes></>, "/quizManual?quizId=7");

beforeEach(() => { localStorage.clear(); jest.resetAllMocks(); setSession({ roles: ["USER"] }); });

describe("instructions page", () => {
  test("shows the quiz's own figures and instructions with correct plurals, no invented claims", async () => {
    examServices.quiz.mockResolvedValue(quiz({ numOfQuestions: 1, maxMarks: 2, durationMinutes: 1 }));
    renderPage();
    expect(await screen.findByRole("heading", { name: "Algebra Basics" })).toBeInTheDocument();
    const facts = screen.getByLabelText("Quiz details");
    expect(within(facts).getByText("1 minute")).toBeInTheDocument();
    expect(within(facts).getByText("2")).toBeInTheDocument(); // total marks
    expect(within(facts).getByText("1 of 3 used")).toBeInTheDocument();
    expect(screen.getByText(/Use only a pen/)).toBeInTheDocument();
    expect(screen.queryByText(/PDF/)).not.toBeInTheDocument();
    expect(screen.queryByText(/practice/)).not.toBeInTheDocument();
    expect(screen.getByLabelText("How the palette works")).toBeInTheDocument();
  });

  test("Start quiz goes to the exam with the quiz's own duration", async () => {
    examServices.quiz.mockResolvedValue(quiz());
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Start quiz" }));
    expect(screen.getByTestId("where")).toHaveTextContent("/questions/?quizId=7&quizTitle=Algebra%20Basics&minutes=20");
  });

  test("when attempts are used up it explains why and cannot start", async () => {
    examServices.quiz.mockResolvedValue(quiz({ attemptsUsed: 3 }));
    renderPage();
    expect(await screen.findByRole("alert")).toHaveTextContent("used all your attempts");
    expect(screen.getByRole("button", { name: "Start quiz" })).toBeDisabled();
  });
});

test("startBlock: window, attempts and empty quiz", () => {
  const now = Date.parse("2026-12-18T10:00:00Z");
  expect(startBlock(quiz(), now)).toBeNull();
  expect(startBlock(quiz({ numOfQuestions: 0 }), now).code).toBe("NO_QUESTIONS");
  expect(startBlock(quiz({ startsAt: "2026-12-19T00:00:00Z" }), now).code).toBe("EXAM_NOT_OPEN");
  expect(startBlock(quiz({ endsAt: "2026-12-17T00:00:00Z" }), now).code).toBe("EXAM_CLOSED");
  expect(startBlock(quiz({ maxAttempts: null, attemptsUsed: 9 }), now)).toBeNull();
});

test("total marks come from the quiz (5 questions x 2 marks = 10); x5 only when the field is absent", () => {
  expect(quizFigures({ numOfQuestions: 5, maxMarks: 10 }).marks).toBe(10);
  expect(quizFigures({ numOfQuestions: 5 }).marks).toBe(25);
});

test("the Actions column is pinned to the right edge of a table", () => {
  render(<DataTable caption="t" rows={[{ id: 1, a: "x" }]} getRowId={(r) => r.id} columns={[{ key: "a", header: "A" }, { key: "actions", header: "Actions", render: () => <button type="button">Go</button> }]} />);
  expect(screen.getByRole("columnheader", { name: "Actions" }).className).toMatch(/sticky right-0/);
  expect(screen.getByRole("button", { name: "Go" }).closest("td").className).toMatch(/sticky right-0/);
});

test("the question palette is a side panel from lg and only hidden below it (no unconditional invisible)", () => {
  render(<ExamShell title="T" answered={0} total={3} palette={<p>pal</p>}><p>q</p></ExamShell>);
  const aside = screen.getByLabelText("Question palette", { selector: "aside" });
  expect(aside.className).toMatch(/lg:static/);
  expect(aside.className).not.toMatch(/(^|\s)invisible(\s|$)/);
  expect(aside.className).toMatch(/max-lg:invisible/);
});
