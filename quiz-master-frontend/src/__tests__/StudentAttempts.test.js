import React from "react";
import { fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import UserQuizResultPage from "../pages/users/UserQuizResultPage";
import MyExamsPage from "../pages/student/MyExamsPage";
import examServices from "../services/examServices";
import quizManageServices from "../services/quizManageServices";
import { startState } from "../lib/publicQuiz";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/examServices");
jest.mock("../services/quizManageServices");

const summary = (id, o = {}) => ({
  id, quizId: 3, quizTitle: `Quiz ${id}`, quizSlug: `q${id}`, attemptNo: 1, status: "PUBLISHED", resultState: "PUBLISHED", resultMessage: null,
  startedAt: "2026-12-19T10:00:00Z", submittedAt: "2026-12-19T10:20:00Z", deadlineAt: "2026-12-19T11:00:00Z",
  result: { score: 8, maxScore: 10, passed: true }, ...o,
});
const page = (items, nextCursor = null) => ({ items, nextCursor });

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "STUDENT")], activeOrganisationId: 1 });
});

describe("My results", () => {
  test("status chips: score with Pass / Fail only when published; Awaiting evaluation and Results held otherwise (no score leaks)", async () => {
    examServices.myAttempts.mockResolvedValue(page([
      summary(1),
      summary(2, { result: { score: 3, maxScore: 10, passed: false } }),
      summary(3, { status: "SUBMITTED", resultState: "AWAITING_EVALUATION", result: null }),
      summary(4, { status: "EVALUATED", resultState: "RESULTS_HELD", result: null }),
    ]));
    renderAt(<UserQuizResultPage />, "/quizResults");
    expect(await screen.findByText("8 / 10")).toBeInTheDocument();
    expect(screen.getByText("Pass")).toBeInTheDocument();
    expect(screen.getByText("3 / 10")).toBeInTheDocument();
    expect(screen.getByText("Fail")).toBeInTheDocument();
    expect(screen.getByText("Awaiting evaluation")).toBeInTheDocument();
    expect(screen.getByText("Results held")).toBeInTheDocument();
  });

  test("a running attempt shows In progress with a Resume link; Table view works", async () => {
    examServices.myAttempts.mockResolvedValue(page([summary(5, { status: "IN_PROGRESS", resultState: "IN_PROGRESS", result: null, deadlineAt: new Date(Date.now() + 600000).toISOString(), submittedAt: null })]));
    renderAt(<UserQuizResultPage />, "/quizResults");
    expect(await screen.findByText("In progress")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Resume Quiz 5" })).toHaveAttribute("href", "/questions/?quizId=3&quizTitle=Quiz%205&attemptId=5");
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    expect(screen.getByRole("table")).toBeInTheDocument();
  });

  test("an attempt whose time is over has no Resume", async () => {
    examServices.myAttempts.mockResolvedValue(page([summary(6, { status: "IN_PROGRESS", resultState: "IN_PROGRESS", result: null, deadlineAt: "2020-01-01T00:00:00Z" })]));
    renderAt(<UserQuizResultPage />, "/quizResults");
    await screen.findByText("In progress");
    expect(screen.queryByRole("link", { name: /Resume/ })).not.toBeInTheDocument();
  });
});

describe("Resume buttons", () => {
  const exam = (o = {}) => ({
    id: 1, title: "Physics Mid-term", description: "", categoryTitle: "Physics", durationMinutes: 45, questionCount: 20, totalMarks: 100, state: "AVAILABLE",
    startsAt: null, endsAt: "2030-01-01T10:00:00Z", maxAttempts: 2, attemptsUsed: 1, engineRequired: false, canStart: true, blockedReason: null, ownerName: "Demo College", inProgressAttemptId: null, ...o,
  });

  test("My exams shows Resume instead of Start quiz when an attempt is running", async () => {
    quizManageServices.myExams.mockResolvedValue(page([exam({ inProgressAttemptId: 41 })]));
    renderAt(<MyExamsPage />, "/my-exams");
    const link = await screen.findByRole("link", { name: "Resume quiz Physics Mid-term" });
    expect(link).toHaveAttribute("href", "/questions/?quizId=1&quizTitle=Physics%20Mid-term&attemptId=41");
    expect(screen.queryByRole("link", { name: /^Start quiz/ })).not.toBeInTheDocument();
  });

  test("My exams keeps Start quiz when nothing is running", async () => {
    quizManageServices.myExams.mockResolvedValue(page([exam()]));
    renderAt(<MyExamsPage />, "/my-exams");
    expect(await screen.findByRole("link", { name: "Start quiz Physics Mid-term" })).toBeInTheDocument();
  });

  test("the public quiz page's button becomes Resume when the status has a running attempt", () => {
    const quiz = { id: 7, slug: "abc", title: "Algebra Basics", free: true, window: { state: "OPEN" }, durationMinutes: 30 };
    const s = startState(quiz, { canStart: false, blockedReason: "ATTEMPTS", inProgressAttemptId: 99 }, true);
    expect(s).toEqual(expect.objectContaining({ kind: "RESUME", label: "Resume", to: "/questions/?quizId=7&quizTitle=Algebra%20Basics&attemptId=99" }));
    expect(startState(quiz, { canStart: true, inProgressAttemptId: null }, true).kind).toBe("START");
  });
});
