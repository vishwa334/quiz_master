import React from "react";
import { Route, Routes, useLocation } from "react-router-dom";
import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import QuizzesPage from "../pages/quizzes/QuizzesPage";
import AllQuizzesPage from "../pages/quizzes/AllQuizzesPage";
import QuizBuilderPage from "../pages/quizzes/QuizBuilderPage";
import quizManageServices from "../services/quizManageServices";
import orgServices from "../services/orgServices";
import { renderAt, setSession, membership } from "../testUtils";
import { quizActions } from "../lib/quizRules";
import { navFor } from "../components/ui/AppShell";

jest.mock("../services/quizManageServices");
jest.mock("../services/orgServices");

const svc = quizManageServices;
const quiz = (o = {}) => ({
  id: 5, title: "Algebra Test", slug: "algebra-test", description: "Warm up", instructions: "", status: "DRAFT", visibility: "ORGANISATION", difficulty: "EASY",
  categoryId: 1, categoryTitle: "Maths", ownerOrganisationId: 1, ownerName: "Demo College", ownerType: "COLLEGE", durationMinutes: 30, startsAt: null, endsAt: null,
  maxAttempts: null, passMarks: null, negativeMarking: false, shuffleQuestions: false, shuffleOptions: false, pricePaise: 0, currency: "INR",
  createdAt: "2026-12-10T10:00:00Z", updatedAt: "2026-12-18T10:00:00Z", version: 3, questionCount: 2, totalMarks: 10, editable: true, ...o,
});
const question = (id, o = {}) => ({
  id, type: "SINGLE_CHOICE", content: `What is ${id} + ${id}?`, marks: 5, negativeMarks: 0, status: "ACTIVE", categoryTitle: "Maths", editable: true, quizCount: 0, inPublishedQuiz: false,
  options: [{ position: 1, text: "A", correct: true }, { position: 2, text: "B", correct: false }], acceptedAnswers: [], createdByName: "Asha Rao", ...o,
});
const link = (q, pos) => ({ position: pos, questionId: q.id, marksOverride: null, effectiveMarks: q.marks, question: q });
const page = (items, nextCursor = null) => ({ items, nextCursor });
const teacher = () => setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "TEACHER")], activeOrganisationId: 1 });

const Where = () => { const l = useLocation(); return <div data-testid="where">{l.pathname + l.search}</div>; };

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  teacher();
  svc.categoryTree.mockResolvedValue([{ id: 1, title: "Maths", status: "ACTIVE", children: [{ id: 2, title: "Algebra", status: "ACTIVE", children: [] }] }]);
  orgServices.listDepartments.mockResolvedValue(page([{ id: 10, name: "Maths dept", status: "ACTIVE" }, { id: 11, name: "Physics dept", status: "ACTIVE" }]));
  orgServices.listMembers.mockResolvedValue(page([{ membershipId: 1, userId: 77, username: "ravi", firstName: "Ravi", lastName: "K", email: "r@x.in", departments: [{ name: "Maths dept" }], registrationNo: "R1" }]));
});

describe("state machine and navigation", () => {
  test("actions offered follow the quiz state machine", () => {
    expect(quizActions(quiz({ status: "DRAFT" }))).toEqual(["edit", "publish", "archive", "duplicate"]);
    expect(quizActions(quiz({ status: "PUBLISHED" }))).toEqual(["edit", "unpublish", "archive", "duplicate"]);
    expect(quizActions(quiz({ status: "ARCHIVED" }))).toEqual(["edit", "restore", "duplicate"]);
    expect(quizActions(quiz({ editable: false }))).toEqual(["edit"]);
  });
  test("each role gets its entries; students get My exams", () => {
    const labels = (k) => navFor(k).map((i) => i.label);
    ["COLLEGE_ADMIN", "TEACHER", "CREATOR", "PLATFORM_ADMIN"].forEach((k) => expect(labels(k)).toEqual(expect.arrayContaining(["Manage quizzes", "Question bank"])));
    expect(labels("PLATFORM_ADMIN")).toEqual(expect.arrayContaining(["All quizzes (read-only)", "Subjects tree"]));
    expect(labels("STUDENT")).toContain("My exams");
    expect(navFor("STUDENT").find((i) => i.label === "My exams").to).toBe("/my-exams");
    expect(labels("STUDENT")).not.toContain("Manage quizzes");
  });
});

describe("quizzes list", () => {
  test("Grid and Table, status badges, cursor Load more, and per-state actions in the menu", async () => {
    svc.listQuizzes
      .mockResolvedValueOnce(page([quiz(), quiz({ id: 6, title: "Geometry", status: "PUBLISHED" })], 6))
      .mockResolvedValueOnce(page([quiz({ id: 7, title: "Calculus", status: "ARCHIVED" })]));
    renderAt(<QuizzesPage />, "/manage/quizzes");
    expect(await screen.findByText("Algebra Test")).toBeInTheDocument();
    expect(screen.getByText("Draft", { selector: "span" })).toBeInTheDocument();
    expect(screen.getByText("Published", { selector: "span" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Calculus")).toBeInTheDocument();
    expect(svc.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: 6 }));
    expect(screen.getByText("Archived", { selector: "span" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    const table = screen.getByRole("table");
    expect(within(table).getByText("Geometry")).toBeInTheDocument();
    fireEvent.click(within(table).getByRole("button", { name: "Actions for Geometry" }));
    expect(screen.getAllByRole("menuitem").map((m) => m.textContent)).toEqual(["Edit", "Unpublish", "Archive", "Duplicate"]);
    fireEvent.keyDown(screen.getByRole("menu"), { key: "Escape" });
    fireEvent.click(within(table).getByRole("button", { name: "Actions for Calculus" }));
    expect(screen.getAllByRole("menuitem").map((m) => m.textContent)).toEqual(["Edit", "Restore", "Duplicate"]);
  });

  test("filters reload from the first page with the chosen values", async () => {
    svc.listQuizzes.mockResolvedValue(page([quiz()]));
    renderAt(<QuizzesPage />, "/manage/quizzes");
    await screen.findByText("Algebra Test");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "DRAFT" } });
    fireEvent.change(screen.getByLabelText("Visibility"), { target: { value: "PRIVATE" } });
    fireEvent.click(screen.getByLabelText("Only mine"));
    await waitFor(() => expect(svc.listQuizzes).toHaveBeenLastCalledWith(expect.objectContaining({ status: "DRAFT", visibility: "PRIVATE", mine: "true" })));
  });

  test("unpublish asks first and then moves the quiz; the list reloads", async () => {
    svc.listQuizzes.mockResolvedValue(page([quiz({ status: "PUBLISHED" })]));
    svc.unpublish.mockResolvedValue(quiz({ status: "DRAFT" }));
    renderAt(<QuizzesPage />, "/manage/quizzes");
    await screen.findByText("Algebra Test");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Algebra Test" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Unpublish Algebra Test" }));
    expect(screen.getByRole("dialog")).toHaveTextContent("Unpublish this quiz?");
    await act(async () => { fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Unpublish" })); });
    expect(svc.unpublish).toHaveBeenCalledWith(5);
    await waitFor(() => expect(svc.listQuizzes).toHaveBeenCalledTimes(2));
  });

  test("the quizzes list shows the server's refusal when a quiz with attempts is unpublished", async () => {
    svc.listQuizzes.mockResolvedValue(page([quiz({ status: "PUBLISHED" })]));
    svc.unpublish.mockRejectedValue({ api: { status: 409, code: "QUIZ_HAS_ATTEMPTS", message: "x" } });
    renderAt(<QuizzesPage />, "/manage/quizzes");
    await screen.findByText("Algebra Test");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Algebra Test" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Unpublish Algebra Test" }));
    await act(async () => { fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Unpublish" })); });
    expect(await screen.findByRole("alert")).toHaveTextContent("Students have already attempted this quiz");
  });

  test("publishing a quiz that fails the checks lists every failed check with a link to fix it", async () => {
    svc.listQuizzes.mockResolvedValue(page([quiz()]));
    svc.publish.mockRejectedValue({ api: { status: 422, code: "QUIZ_NOT_PUBLISHABLE", message: "x", data: { questions: "Add at least one question", durationMinutes: "Set how many minutes the exam lasts" } } });
    renderAt(<QuizzesPage />, "/manage/quizzes");
    await screen.findByText("Algebra Test");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Algebra Test" }));
    await act(async () => { fireEvent.click(screen.getByRole("menuitem", { name: "Publish Algebra Test" })); });
    const list = await screen.findByRole("list", { name: "Publish problems" });
    expect(within(list).getByText("Add at least one question")).toBeInTheDocument();
    expect(within(list).getByText("Set how many minutes the exam lasts")).toBeInTheDocument();
    expect(within(list).getAllByRole("link", { name: "Fix it" })[1]).toHaveAttribute("href", "/manage/quizzes/5?tab=settings");
  });

  test("a quiz the person cannot change only offers View", async () => {
    svc.listQuizzes.mockResolvedValue(page([quiz({ editable: false })]));
    renderAt(<QuizzesPage />, "/manage/quizzes");
    await screen.findByText("Algebra Test");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Algebra Test" }));
    expect(screen.getAllByRole("menuitem").map((m) => m.textContent)).toEqual(["View"]);
  });

  test("platform All quizzes is read-only with an owner column, in Grid and Table", async () => {
    setSession({ roles: ["ADMIN"] });
    svc.adminListQuizzes.mockResolvedValue(page([quiz({ ownerName: "Other College" })]));
    renderAt(<AllQuizzesPage />, "/admin/all-quizzes");
    expect(await screen.findByText("Algebra Test")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Actions for/ })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    const table = screen.getByRole("table");
    expect(within(table).getByRole("columnheader", { name: "Owner" })).toBeInTheDocument();
    expect(within(table).getByText("Other College")).toBeInTheDocument();
    expect(within(table).queryByRole("columnheader", { name: "Actions" })).not.toBeInTheDocument();
  });
});

describe("quiz builder", () => {
  const renderBuilder = (path) => renderAt(
    <>
      <Where />
      <Routes>
        <Route path="/manage/quizzes/new" element={<QuizBuilderPage />} />
        <Route path="/manage/quizzes/:id" element={<QuizBuilderPage />} />
      </Routes>
    </>, path);

  test("create: details first, then it opens the Questions tab of the new quiz", async () => {
    svc.createQuiz.mockResolvedValue(quiz({ id: 9, title: "Fresh quiz", questionCount: 0 }));
    svc.getQuiz.mockResolvedValue(quiz({ id: 9, title: "Fresh quiz", questionCount: 0 }));
    svc.listQuizQuestions.mockResolvedValue([]);
    renderBuilder("/manage/quizzes/new");
    expect(screen.getByRole("tab", { name: "Questions" })).toBeDisabled();
    fireEvent.change(screen.getByLabelText(/^Title/), { target: { value: "Fresh quiz" } });
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Create quiz" })); });
    expect(svc.createQuiz).toHaveBeenCalledWith(expect.objectContaining({ title: "Fresh quiz", visibility: "ORGANISATION" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/manage/quizzes/9?tab=questions"));
    expect(await screen.findByRole("button", { name: "Add from question bank" })).toBeInTheDocument();
  });

  test("unpublishing a quiz that has attempts shows the server's reason on the page (409 QUIZ_HAS_ATTEMPTS)", async () => {
    svc.getQuiz.mockResolvedValue(quiz({ status: "PUBLISHED" }));
    svc.listQuizQuestions.mockResolvedValue([]);
    svc.unpublish.mockRejectedValue({ api: { status: 409, code: "QUIZ_HAS_ATTEMPTS", message: "Students have already attempted this quiz, so it cannot go back to draft. Archive it instead." } });
    renderBuilder("/manage/quizzes/5");
    const unpublish = await screen.findByRole("button", { name: "Unpublish" });
    await act(async () => { fireEvent.click(unpublish); });
    expect(await screen.findByRole("alert")).toHaveTextContent("Students have already attempted this quiz");
    expect(screen.getByText("Published", { selector: "span" })).toBeInTheDocument();
  });

  test("a successful state change shows a success message on the page", async () => {
    svc.getQuiz.mockResolvedValue(quiz({ status: "PUBLISHED" }));
    svc.listQuizQuestions.mockResolvedValue([]);
    svc.unpublish.mockResolvedValue(quiz({ status: "DRAFT" }));
    renderBuilder("/manage/quizzes/5");
    const unpublish = await screen.findByRole("button", { name: "Unpublish" });
    await act(async () => { fireEvent.click(unpublish); });
    expect(await screen.findByRole("status")).toHaveTextContent("Quiz unpublished.");
  });

  test("a too-short title is flagged and nothing is sent", async () => {
    renderBuilder("/manage/quizzes/new");
    fireEvent.change(screen.getByLabelText(/^Title/), { target: { value: "ab" } });
    expect(screen.getByText(/title of at least 3/)).toBeInTheDocument();
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Create quiz" })); });
    expect(svc.createQuiz).not.toHaveBeenCalled();
  });

  test("question picker: filter, select several, add, reorder, override marks and save", async () => {
    const q1 = question(1); const q2 = question(2, { type: "MULTIPLE_CHOICE" }); const q3 = question(3);
    svc.getQuiz.mockResolvedValue(quiz({ questionCount: 1 }));
    svc.listQuizQuestions.mockResolvedValue([link(q1, 1)]);
    svc.listQuestions.mockResolvedValue(page([q1, q2, q3]));
    svc.setQuizQuestions.mockImplementation(async (id, list) => list.map((l, i) => link({ 1: q1, 2: q2, 3: q3 }[l.questionId], i + 1)));
    renderBuilder("/manage/quizzes/5?tab=questions");
    expect(await screen.findByText(/1\. What is 1 \+ 1/)).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Add from question bank" }));
    const picker = await screen.findByRole("dialog");
    await within(picker).findByText("What is 2 + 2?");
    expect(within(picker).getByLabelText("Select question 1")).toBeDisabled(); // already in the quiz
    fireEvent.change(within(picker).getByLabelText("Type"), { target: { value: "MULTIPLE_CHOICE" } });
    await waitFor(() => expect(svc.listQuestions).toHaveBeenLastCalledWith(expect.objectContaining({ type: "MULTIPLE_CHOICE" })));
    fireEvent.click(within(picker).getByLabelText("Select question 2"));
    fireEvent.click(within(picker).getByLabelText("Select question 3"));
    fireEvent.click(within(picker).getByRole("button", { name: "Add 2 questions" }));
    expect(await screen.findByText(/2\. What is 2 \+ 2/)).toBeInTheDocument();
    expect(screen.getByText("Unsaved changes")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Move question 3 up" }));
    fireEvent.change(screen.getByLabelText("Marks for question 1"), { target: { value: "8" } });
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Save questions" })); });
    expect(svc.setQuizQuestions).toHaveBeenCalledWith(5, [
      { questionId: 1, marksOverride: 8 },
      { questionId: 3, marksOverride: null },
      { questionId: 2, marksOverride: null },
    ]);
  });

  test("inline new question is created in the quiz and appears in the list", async () => {
    const q1 = question(1); const fresh = question(20, { content: "Brand new question" });
    svc.getQuiz.mockResolvedValue(quiz({ questionCount: 1 }));
    svc.listQuizQuestions.mockResolvedValue([link(q1, 1)]);
    svc.addNewQuestion.mockResolvedValue(link(fresh, 2));
    renderBuilder("/manage/quizzes/5?tab=questions");
    await screen.findByText(/1\. What is 1 \+ 1/);
    fireEvent.click(screen.getByRole("button", { name: "New question" }));
    const dlg = await screen.findByRole("dialog");
    fireEvent.change(within(dlg).getByLabelText("Question type"), { target: { value: "DESCRIPTIVE" } });
    fireEvent.change(within(dlg).getByLabelText(/^Question( \*)?$/), { target: { value: "Brand new question" } });
    await act(async () => { fireEvent.click(within(dlg).getByRole("button", { name: "Add to quiz" })); });
    expect(svc.addNewQuestion).toHaveBeenCalledWith(5, expect.objectContaining({ type: "DESCRIPTIVE", content: "Brand new question" }));
    expect(await screen.findByText(/2\. Brand new question/)).toBeInTheDocument();
  });

  test("a published quiz has its questions locked with the reason", async () => {
    svc.getQuiz.mockResolvedValue(quiz({ status: "PUBLISHED" }));
    svc.listQuizQuestions.mockResolvedValue([link(question(1), 1)]);
    renderBuilder("/manage/quizzes/5?tab=questions");
    expect(await screen.findByText(/Unpublish it to change its questions/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Add from question bank" })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save questions" })).not.toBeInTheDocument();
  });

  test("publish shows every failed check inline next to its field and on its tab", async () => {
    svc.getQuiz.mockResolvedValue(quiz({ durationMinutes: null, passMarks: 50 }));
    svc.listQuizQuestions.mockResolvedValue([link(question(1), 1)]);
    svc.publish.mockRejectedValue({ api: { status: 422, code: "QUIZ_NOT_PUBLISHABLE", message: "x", data: { durationMinutes: "Set how many minutes the exam lasts", passMarks: "Pass marks (50) are more than the total marks (5)", slug: "This link name is used by another of your quizzes", "questions[1]": "This question is archived; remove it or restore it" } } });
    renderBuilder("/manage/quizzes/5");
    await screen.findByRole("button", { name: "Publish" });
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Publish" })); });
    expect(svc.publish).toHaveBeenCalledWith(5);
    expect(await screen.findByText("This quiz cannot be published yet. Fix these and publish again:")).toBeInTheDocument();
    expect(screen.getAllByText(/This link name is used by another/).length).toBeGreaterThan(1); // banner + field
    expect(screen.getByRole("tab", { name: /Settings/ })).toHaveTextContent("2");
    fireEvent.click(screen.getByRole("tab", { name: /Settings/ }));
    expect(screen.getAllByText(/Set how many minutes the exam lasts/).length).toBeGreaterThan(1);
    expect(screen.getAllByText(/Pass marks \(50\)/).length).toBeGreaterThan(1);
    fireEvent.click(screen.getByRole("tab", { name: /Questions/ }));
    expect(screen.getAllByText(/This question is archived/).length).toBeGreaterThan(1);
  });

  test("publishing a clean college quiz opens the Assign tab", async () => {
    svc.getQuiz.mockResolvedValue(quiz());
    svc.listQuizQuestions.mockResolvedValue([link(question(1), 1)]);
    svc.publish.mockResolvedValue(quiz({ status: "PUBLISHED" }));
    svc.listAssignments.mockResolvedValue(page([]));
    renderBuilder("/manage/quizzes/5");
    await screen.findByRole("button", { name: "Publish" });
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Publish" })); });
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("tab=assign"));
    expect(await screen.findByRole("button", { name: /Assign to/ })).toBeInTheDocument();
  });

  test("Assign tab exists only for college quizzes shared with the college; creators have none but can price", async () => {
    setSession({ roles: ["USER"], memberships: [{ ...membership(2, "My workspace", "CREATOR"), organisationType: "INDIVIDUAL" }], activeOrganisationId: 2 });
    svc.getQuiz.mockResolvedValue(quiz({ visibility: "PRIVATE", ownerType: "INDIVIDUAL" }));
    svc.listQuizQuestions.mockResolvedValue([]);
    renderBuilder("/manage/quizzes/5");
    await screen.findByRole("tab", { name: "Details" });
    expect(screen.queryByRole("tab", { name: "Assign" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab", { name: "Settings" }));
    expect(screen.getByLabelText(/^Price/)).toBeInTheDocument();
  });

  test("colleges cannot set a price", async () => {
    svc.getQuiz.mockResolvedValue(quiz());
    svc.listQuizQuestions.mockResolvedValue([]);
    renderBuilder("/manage/quizzes/5?tab=settings");
    await screen.findByLabelText(/Duration/);
    expect(screen.queryByLabelText(/^Price/)).not.toBeInTheDocument();
  });

  test("preview shows the quiz as a student sees it", async () => {
    svc.getQuiz.mockResolvedValue(quiz({ instructions: "No phones" }));
    svc.listQuizQuestions.mockResolvedValue([link(question(1), 1)]);
    renderBuilder("/manage/quizzes/5?tab=preview");
    expect(await screen.findByText("No phones")).toBeInTheDocument();
    expect(screen.getByLabelText("Preview of question 1")).toHaveTextContent("What is 1 + 1?");
  });
});

describe("assign tab", () => {
  const renderAssign = () => renderAt(<Routes><Route path="/manage/quizzes/:id" element={<QuizBuilderPage />} /></Routes>, "/manage/quizzes/5?tab=assign");
  beforeEach(() => {
    svc.getQuiz.mockResolvedValue(quiz({ status: "PUBLISHED" }));
    svc.listQuizQuestions.mockResolvedValue([]);
  });

  test("pick departments and students, assign, and list/remove assignments (Grid and Table)", async () => {
    svc.listAssignments.mockResolvedValue(page([{ id: 100, quizId: 5, targetType: "DEPARTMENT", departmentId: 10, departmentName: "Maths dept", studentCount: 30, assignedByName: "Asha Rao", assignedAt: "2026-12-18T09:00:00Z" }]));
    svc.assign.mockResolvedValue({ created: [{ id: 101 }, { id: 102 }], alreadyAssigned: 0 });
    svc.unassign.mockResolvedValue(null);
    renderAssign();
    expect(await screen.findByLabelText("Select Ravi K")).toBeInTheDocument();
    expect(orgServices.listMembers).toHaveBeenCalledWith(expect.objectContaining({ role: "STUDENT", status: "ACTIVE" }));
    fireEvent.click(screen.getByLabelText("Physics dept"));
    fireEvent.click(screen.getByLabelText("Select Ravi K"));
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Assign to 1 department and 1 student" })); });
    expect(svc.assign).toHaveBeenCalledWith(5, { departmentIds: [11], userIds: [77] });
    await waitFor(() => expect(svc.listAssignments).toHaveBeenCalledTimes(2));
    fireEvent.click(screen.getAllByRole("button", { name: "Table" })[1]);
    fireEvent.click(await screen.findByRole("button", { name: "Remove assignment of Maths dept" }));
    await act(async () => { fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Remove" })); });
    expect(svc.unassign).toHaveBeenCalledWith(5, 100);
  });

  test("the server's refusal (for example a teacher outside the department) is shown", async () => {
    svc.listAssignments.mockResolvedValue(page([]));
    svc.assign.mockRejectedValue({ api: { status: 403, message: "You can only assign to departments you teach" } });
    renderAssign();
    fireEvent.click(await screen.findByLabelText("Maths dept"));
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: /Assign to 1 department/ })); });
    expect(await screen.findByText("You can only assign to departments you teach")).toBeInTheDocument();
  });
});
