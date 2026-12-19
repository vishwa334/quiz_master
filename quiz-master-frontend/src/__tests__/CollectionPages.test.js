import React from "react";
import { screen, fireEvent, within } from "@testing-library/react";
import UserQuizzesPage from "../pages/users/UserQuizzesPage";
import UserQuizResultPage from "../pages/users/UserQuizResultPage";
import AdminQuizzesPage from "../pages/admin/quizzes/AdminQuizzesPage";
import AdminCategoriesPage from "../pages/admin/categories/AdminCategoriesPage";
import AdminAuditPage from "../pages/admin/AdminAuditPage";
import MembersView from "../components/org/MembersView";
import quizzesServices from "../services/quizzesServices";
import categoriesServices from "../services/categoriesServices";
import examServices from "../services/examServices";
import adminServices from "../services/adminServices";
import orgServices from "../services/orgServices";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/quizzesServices");
jest.mock("../services/categoriesServices");
jest.mock("../services/examServices");
jest.mock("../services/adminServices");
jest.mock("../services/orgServices");

const QUIZ = { quizId: 3, title: "Algebra Basics", description: "Warm up", category: { catId: 1, title: "Maths" }, numOfQuestions: 1 };

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ roles: ["ADMIN"] });
});

test("student quizzes: grid cards with Start quiz and plurals, table on request, old design gone", async () => {
  quizzesServices.fetchQuizzes.mockResolvedValue([QUIZ, { ...QUIZ, quizId: 4, title: "Geometry", numOfQuestions: 4 }]);
  renderAt(<UserQuizzesPage />, "/quizzes");
  expect(await screen.findByText("Algebra Basics")).toBeInTheDocument();
  expect(screen.getByText("1 question")).toBeInTheDocument();
  expect(screen.getByText("4 questions")).toBeInTheDocument();
  expect(screen.queryByText(/Marks :/)).not.toBeInTheDocument();
  expect(screen.getAllByRole("link", { name: /Start quiz/ })[0]).toHaveAttribute("href", "/quizManual?quizId=3");
  fireEvent.click(screen.getByRole("button", { name: "Table" }));
  const table = screen.getByRole("table");
  expect(within(table).getByText("Algebra Basics")).toBeInTheDocument();
  expect(within(table).getByText("4 minutes")).toBeInTheDocument();
});

test("student results render in grid and table", async () => {
  setSession({ roles: ["USER"] });
  examServices.myAttempts.mockResolvedValue({ items: [{ id: 1, quizId: 3, quizTitle: "Algebra Basics", attemptNo: 1, status: "PUBLISHED", resultState: "PUBLISHED", startedAt: "2026-12-18T10:15:30", submittedAt: "2026-12-18T10:30:00", result: { score: 5, maxScore: 5, passed: true } }], nextCursor: null });
  renderAt(<UserQuizResultPage />, "/quizResults");
  expect(await screen.findByText("Algebra Basics")).toBeInTheDocument();
  expect(screen.getByText("2026-12-18 10:15")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Table" }));
  expect(screen.getByRole("table")).toBeInTheDocument();
});

test("admin quizzes: table by default, grid shows the quiz card with an Actions menu", async () => {
  quizzesServices.fetchQuizzes.mockResolvedValue([QUIZ]);
  renderAt(<AdminQuizzesPage />, "/adminQuizzes");
  expect(await screen.findByRole("table")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Grid" }));
  expect(screen.queryByRole("table")).not.toBeInTheDocument();
  expect(screen.queryByRole("link", { name: /Start quiz/ })).not.toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Actions for Algebra Basics" }));
  expect(screen.getByRole("menuitem", { name: "Update Algebra Basics" })).toBeInTheDocument();
  expect(screen.getByRole("menuitem", { name: "Delete Algebra Basics" })).toBeInTheDocument();
});

test("admin categories offer both views", async () => {
  categoriesServices.fetchCategories.mockResolvedValue([{ catId: 1, title: "Maths", description: "Numbers" }]);
  renderAt(<AdminCategoriesPage />, "/adminCategories");
  expect(await screen.findByRole("table")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Grid" }));
  expect(screen.getByText("Maths")).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Actions for Maths" })).toBeInTheDocument();
});

test("audit log (admin) offers both views", async () => {
  adminServices.listAudit.mockResolvedValue({ items: [{ id: 1, at: "2026-12-18T10:00:00Z", action: "ORG_APPROVED", targetType: "ORG", targetId: 4, actorUserId: 1, details: "ok" }], nextCursor: null });
  renderAt(<AdminAuditPage />, "/admin/audit-log");
  expect(await screen.findByRole("table")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Grid" }));
  expect(screen.queryByRole("table")).not.toBeInTheDocument();
  expect(screen.getByText("ORG_APPROVED")).toBeInTheDocument();
});

test("members: bulk selection works with the checkbox on each card in Grid view", async () => {
  setSession({ memberships: [membership(1, "Alpha", "COLLEGE_ADMIN")], activeOrganisationId: 1 });
  const m = (id, first) => ({ membershipId: id, userId: 70 + id, username: first.toLowerCase(), firstName: first, lastName: "Lee", email: `${first}@x.com`, role: "STUDENT", status: "PENDING", registrationNo: "R", departments: [], createdAt: "2026-12-01T00:00:00Z" });
  orgServices.listDepartments.mockResolvedValue({ items: [], nextCursor: null });
  orgServices.listMembers.mockResolvedValue({ items: [m(10, "Sam"), m(11, "Tia")], nextCursor: null });
  renderAt(<MembersView mode="admin" />, "/college/members");
  await screen.findByRole("table");
  fireEvent.click(screen.getByRole("button", { name: "Grid" }));
  expect(screen.queryByRole("table")).not.toBeInTheDocument();
  fireEvent.click(await screen.findByLabelText("Select Sam Lee"));
  fireEvent.click(screen.getByLabelText("Select Tia Lee"));
  const bar = screen.getByRole("region", { name: "Bulk actions" });
  expect(within(bar).getByText("2 selected")).toBeInTheDocument();
  // selection survives switching to the table
  fireEvent.click(screen.getByRole("button", { name: "Table" }));
  expect(screen.getByLabelText("Select Sam Lee")).toBeChecked();
});
