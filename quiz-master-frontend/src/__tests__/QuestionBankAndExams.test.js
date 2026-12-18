import React from "react";
import { act, fireEvent, screen, within } from "@testing-library/react";
import QuestionBankPage from "../pages/questions/QuestionBankPage";
import QuestionImportPage from "../pages/questions/QuestionImportPage";
import CategoryTreePage from "../pages/admin/categories/CategoryTreePage";
import MyExamsPage from "../pages/student/MyExamsPage";
import quizManageServices from "../services/quizManageServices";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/quizManageServices");

const svc = quizManageServices;
const page = (items, nextCursor = null) => ({ items, nextCursor });
const question = (id, o = {}) => ({
  id, type: "SINGLE_CHOICE", content: `What is ${id} + ${id}?`, marks: 5, negativeMarks: 0, status: "ACTIVE", categoryTitle: "Maths", editable: true, quizCount: 0, inPublishedQuiz: false,
  options: [{ position: 1, text: "A", correct: true }, { position: 2, text: "B", correct: false }], acceptedAnswers: [], createdByName: "Asha Rao", ...o,
});

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "TEACHER")], activeOrganisationId: 1 });
  svc.categoryTree.mockResolvedValue([{ id: 1, title: "Maths", status: "ACTIVE", children: [] }]);
});

describe("question bank", () => {
  test("list in Grid and Table, actions, duplicate and archive; a locked question offers duplicate", async () => {
    svc.listQuestions.mockResolvedValue(page([question(1), question(2, { inPublishedQuiz: true, quizCount: 1 })]));
    svc.duplicateQuestion.mockResolvedValue(question(3));
    svc.archiveQuestion.mockResolvedValue(question(1, { status: "ARCHIVED" }));
    renderAt(<QuestionBankPage />, "/manage/questions");
    expect(await screen.findByRole("table")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Grid" }));
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
    expect(screen.getByText("What is 2 + 2?")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    fireEvent.click(screen.getByRole("button", { name: "Actions for question 2" }));
    expect(screen.getAllByRole("menuitem").map((m) => m.textContent)).toEqual(["View", "Duplicate", "Archive"]);
    fireEvent.click(screen.getByRole("menuitem", { name: "View question 2" }));
    expect(screen.getByText(/in a published quiz/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Duplicate to edit" })).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: "Save question" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Close dialog" }));
    fireEvent.click(screen.getByRole("button", { name: "Actions for question 1" }));
    await act(async () => { fireEvent.click(screen.getByRole("menuitem", { name: "Archive question 1" })); });
    await act(async () => { fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Archive" })); });
    expect(svc.archiveQuestion).toHaveBeenCalledWith(1);
  });

  test("cursor Load more asks for the next page", async () => {
    svc.listQuestions.mockResolvedValueOnce(page([question(1)], 1)).mockResolvedValueOnce(page([question(2)]));
    renderAt(<QuestionBankPage />, "/manage/questions");
    await screen.findByText("What is 1 + 1?");
    fireEvent.click(screen.getByRole("button", { name: "Load more" }));
    expect(await screen.findByText("What is 2 + 2?")).toBeInTheDocument();
    expect(svc.listQuestions).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: 1 }));
  });

  test("new question is created from the editor", async () => {
    svc.listQuestions.mockResolvedValue(page([]));
    svc.createQuestion.mockResolvedValue(question(9));
    renderAt(<QuestionBankPage />, "/manage/questions");
    await screen.findByText("No questions found");
    fireEvent.click(screen.getByRole("button", { name: "New question" }));
    const dlg = await screen.findByRole("dialog");
    fireEvent.change(within(dlg).getByLabelText("Question type"), { target: { value: "DESCRIPTIVE" } });
    fireEvent.change(within(dlg).getByLabelText(/^Question( \*)?$/), { target: { value: "Explain gravity" } });
    await act(async () => { fireEvent.click(within(dlg).getByRole("button", { name: "Save question" })); });
    expect(svc.createQuestion).toHaveBeenCalledWith(expect.objectContaining({ type: "DESCRIPTIVE", content: "Explain gravity" }));
  });

  test("CSV import wizard: upload, preview with row errors and error download, then commit", async () => {
    const view = { id: 4, status: "PREVIEWED", fileName: "q.csv", totalRows: 3, validRows: 2, errorRows: 1 };
    svc.uploadImport.mockResolvedValue(view);
    svc.listImportRows.mockResolvedValue(page([
      { id: 1, rowNo: 1, outcome: "VALID", cells: { type: "SINGLE_CHOICE", question: "Q one" }, errors: {} },
      { id: 2, rowNo: 2, outcome: "ERROR", cells: { type: "SINGLE_CHOICE", question: "Q two" }, errors: { correct: "Mark exactly one option as correct" } },
    ]));
    svc.commitImport.mockResolvedValue({ ...view, status: "IMPORTED", createdCount: 2, skippedCount: 1 });
    renderAt(<QuestionImportPage />, "/manage/questions/import");
    const file = new File(["type,question\n"], "q.csv", { type: "text/csv" });
    fireEvent.change(screen.getByLabelText(/^CSV file/), { target: { files: [file] } });
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Upload and preview" })); });
    expect(await screen.findByText("Mark exactly one option as correct")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Download errors (CSV)" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    expect(screen.getByRole("table")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Import 2 questions" }));
    await act(async () => { fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Import" })); });
    expect(svc.commitImport).toHaveBeenCalledWith(4);
    expect(await screen.findByText("Questions created")).toBeInTheDocument();
  });

  test("the import wizard rejects a file that is not a .csv before uploading", async () => {
    renderAt(<QuestionImportPage />, "/manage/questions/import");
    fireEvent.change(screen.getByLabelText(/^CSV file/), { target: { files: [new File(["x"], "q.txt")] } });
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Upload and preview" })); });
    expect(screen.getByText("The file must be a .csv file.")).toBeInTheDocument();
    expect(svc.uploadImport).not.toHaveBeenCalled();
  });
});

describe("categories admin", () => {
  test("tree as Grid and Table; add a subcategory; restore an archived one", async () => {
    setSession({ roles: ["ADMIN"] });
    svc.adminCategoryTree.mockResolvedValue([
      { id: 1, title: "Maths", slug: "maths", sortOrder: 0, status: "ACTIVE", children: [{ id: 2, title: "Algebra", slug: "algebra", sortOrder: 0, status: "ARCHIVED", children: [] }] },
    ]);
    svc.createCategory.mockResolvedValue({ id: 3 });
    svc.restoreCategory.mockResolvedValue({ id: 2 });
    renderAt(<CategoryTreePage />, "/manage/categories");
    expect(await screen.findByRole("table")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Grid" }));
    expect(screen.queryByRole("table")).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    fireEvent.click(screen.getByRole("button", { name: "Actions for Maths" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Add subcategory to Maths" }));
    const dlg = screen.getByRole("dialog");
    fireEvent.change(within(dlg).getByLabelText(/^Name/), { target: { value: "Geometry" } });
    await act(async () => { fireEvent.click(within(dlg).getByRole("button", { name: "Save" })); });
    expect(svc.createCategory).toHaveBeenCalledWith(expect.objectContaining({ title: "Geometry", parentId: 1, slug: "geometry" }));
    fireEvent.click(screen.getByRole("button", { name: "Actions for Algebra" }));
    await act(async () => { fireEvent.click(screen.getByRole("menuitem", { name: "Restore Algebra" })); });
    expect(svc.restoreCategory).toHaveBeenCalledWith(2);
  });
});

describe("student My exams", () => {
  const exam = (o = {}) => ({
    id: 1, title: "Physics Mid-term", description: "Chapters 1-4", categoryTitle: "Physics", durationMinutes: 45, questionCount: 20, totalMarks: 100, state: "AVAILABLE",
    startsAt: null, endsAt: "2030-01-01T10:00:00Z", maxAttempts: 2, attemptsUsed: 0, engineRequired: false, canStart: true, blockedReason: null, ownerName: "Demo College", ...o,
  });
  beforeEach(() => setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "STUDENT")], activeOrganisationId: 1 }));

  test("Available / Upcoming / Closed tabs call the API with their state and show Grid and Table", async () => {
    const upcoming = exam({ id: 2, title: "Chem Quiz", state: "UPCOMING", canStart: false, blockedReason: "EXAM_NOT_OPEN", startsAt: new Date(Date.now() + 2 * 3600 * 1000 + 5 * 60 * 1000).toISOString() });
    svc.myExams.mockImplementation(async ({ state }) => page(state === "AVAILABLE" ? [exam()] : state === "UPCOMING" ? [upcoming] : [exam({ id: 3, title: "Old Quiz", state: "CLOSED", canStart: false, blockedReason: "EXAM_CLOSED" })]));
    renderAt(<MyExamsPage />, "/my-exams");
    expect(await screen.findByText("Physics Mid-term")).toBeInTheDocument();
    expect(svc.myExams).toHaveBeenCalledWith(expect.objectContaining({ state: "AVAILABLE" }));
    expect(screen.getByRole("link", { name: "Start quiz Physics Mid-term" })).toHaveAttribute("href", "/quizManual?quizId=1&minutes=45");
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    expect(within(screen.getByRole("table")).getByText("0 of 2 used")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("tab", { name: "Upcoming" }));
    expect(await screen.findByText("Chem Quiz")).toBeInTheDocument();
    expect(svc.myExams).toHaveBeenCalledWith(expect.objectContaining({ state: "UPCOMING" }));
    expect(screen.getAllByText(/Starts in 2 hours/).length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "Start quiz Chem Quiz" })).toBeDisabled();

    fireEvent.click(screen.getByRole("tab", { name: "Closed" }));
    expect(await screen.findByText("Old Quiz")).toBeInTheDocument();
    expect(screen.getAllByText("This exam is closed").length).toBeGreaterThan(0);
  });

  test("a quiz that needs the new exam engine shows why Start is disabled", async () => {
    svc.myExams.mockResolvedValue(page([exam({ canStart: false, blockedReason: "REQUIRES_EXAM_ENGINE", engineRequired: true })]));
    renderAt(<MyExamsPage />, "/my-exams");
    expect((await screen.findAllByText("Opens with the new exam engine")).length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "Start quiz Physics Mid-term" })).toBeDisabled();
  });

  test("attempts exhausted is explained and cursor Load more works", async () => {
    svc.myExams
      .mockResolvedValueOnce(page([exam({ canStart: false, blockedReason: "ATTEMPTS_EXHAUSTED", attemptsUsed: 2 })], 1))
      .mockResolvedValueOnce(page([exam({ id: 8, title: "Second page quiz" })]));
    renderAt(<MyExamsPage />, "/my-exams");
    expect(await screen.findByText("No attempts left")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Second page quiz")).toBeInTheDocument();
    expect(svc.myExams).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: 1 }));
  });

  test("an empty tab explains itself", async () => {
    svc.myExams.mockResolvedValue(page([]));
    renderAt(<MyExamsPage />, "/my-exams");
    expect(await screen.findByText("Nothing to take right now")).toBeInTheDocument();
  });
});
