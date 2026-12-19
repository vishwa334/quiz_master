import React from "react";
import { Route, Routes, useLocation } from "react-router-dom";
import { fireEvent, screen, waitFor, within } from "@testing-library/react";
import ImageUploader from "../components/ui/ImageUploader";
import ResultCard from "../components/results/ResultCard";
import ResultCardPage from "../pages/results/ResultCardPage";
import ReviewPage from "../pages/results/ReviewPage";
import MyCertificatesPage from "../pages/results/MyCertificatesPage";
import StudentResultsPage from "../pages/results/StudentResultsPage";
import GradeScalePage from "../pages/results/GradeScalePage";
import VerifyPage from "../pages/public/VerifyPage";
import UserQuizResultPage from "../pages/users/UserQuizResultPage";
import CollegeProfilePage from "../pages/college/CollegeProfilePage";
import ProfilePage from "../pages/ProfilePage";
import QuizAttemptsTab from "../components/attempts/QuizAttemptsTab";
import QuizSettingsTab from "../components/quiz/builder/QuizSettingsTab";
import resultServices from "../services/resultServices";
import attemptServices from "../services/attemptServices";
import examServices from "../services/examServices";
import orgServices from "../services/orgServices";
import accountServices from "../services/accountServices";
import { formFromQuiz, toQuizRequest } from "../lib/quizForm";
import { validateBands, resultMessage } from "../lib/resultRules";
import { saveBlob } from "../lib/download";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/resultServices");
jest.mock("../services/attemptServices");
jest.mock("../services/examServices");
jest.mock("../services/orgServices");
jest.mock("../services/accountServices");
jest.mock("../lib/download");

const page = (items, nextCursor = null) => ({ items, nextCursor });
const apiError = (status, code, message, fields = {}) => Object.assign(new Error(message), { api: { status, code, message, fields } });
const Where = () => { const l = useLocation(); return <div data-testid="where">{l.pathname}</div>; };

const card = (o = {}) => ({
  attemptId: 7, state: "PUBLISHED", showGrades: true,
  branding: { type: "COLLEGE", name: "Demo College", logoUrl: "/media/logo.png" },
  student: { name: "Asha Rao", username: "asha", registrationNo: "R-101", departments: ["Physics"], organisation: "Demo College", photoUrl: "/media/asha.jpg" },
  exam: { quizId: 5, title: "Mixed Quiz", categoryPath: ["Science", "Physics"], attemptNo: 2, startedAt: "2026-12-19T10:00:00Z", submittedAt: "2026-12-19T10:20:00Z", timeTakenSeconds: 1200 },
  score: { maxScore: 50, obtained: 42, percentage: 84, grade: "A", passed: true, passMarks: 20, correct: 8, incorrect: 1, unattempted: 1, byType: [{ type: "MCQ_SINGLE", questions: 8, maxMarks: 40, obtainedMarks: 36 }] },
  evaluatedBy: "Mr Teacher", publishedAt: "2026-12-20T09:00:00Z", verificationCode: "QM-7K3D-9XPA", verifyUrl: "https://qm.example/verify/QM-7K3D-9XPA", ...o,
});

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  global.URL.createObjectURL = jest.fn(() => "blob:preview");
  global.URL.revokeObjectURL = jest.fn();
  setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "STUDENT")], activeOrganisationId: 1 });
});

describe("ImageUploader (photo and logo)", () => {
  const png = () => new File(["x"], "me.png", { type: "image/png" });
  const renderUploader = (props = {}) => renderAt(<ImageUploader label="Photo" imageUrl={null} fallback={<span>AR</span>} onUpload={jest.fn()} onRemove={jest.fn()} {...props} />);

  test("previews the chosen image, uploads it and reports the new address", async () => {
    const onUpload = jest.fn().mockResolvedValue({ url: "/media/new.png" });
    const onChange = jest.fn();
    renderUploader({ onUpload, onChange });
    fireEvent.change(screen.getByLabelText("Choose photo file"), { target: { files: [png()] } });
    expect(await screen.findByAltText("New photo preview")).toHaveAttribute("src", "blob:preview");
    fireEvent.click(screen.getByRole("button", { name: "Save photo" }));
    await waitFor(() => expect(onChange).toHaveBeenCalledWith("/media/new.png"));
    expect(onUpload).toHaveBeenCalledTimes(1);
  });

  test("refuses a file that is not PNG, JPEG or WebP before sending it", () => {
    const onUpload = jest.fn();
    renderUploader({ onUpload });
    fireEvent.change(screen.getByLabelText("Choose photo file"), { target: { files: [new File(["x"], "a.svg", { type: "image/svg+xml" })] } });
    expect(screen.getByRole("alert")).toHaveTextContent("Only PNG, JPEG or WebP");
    expect(onUpload).not.toHaveBeenCalled();
  });

  test("removing asks first, then calls remove and reports no image", async () => {
    const onRemove = jest.fn().mockResolvedValue({ url: null });
    const onChange = jest.fn();
    renderUploader({ imageUrl: "/media/old.png", onRemove, onChange });
    fireEvent.click(screen.getByRole("button", { name: "Remove photo" }));
    expect(onRemove).not.toHaveBeenCalled();
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Remove" }));
    await waitFor(() => expect(onChange).toHaveBeenCalledWith(null));
  });

  test("shows the server's message when the upload fails", async () => {
    renderUploader({ onUpload: jest.fn().mockRejectedValue(apiError(400, "VALIDATION_FAILED", "The file is not an image")) });
    fireEvent.change(screen.getByLabelText("Choose photo file"), { target: { files: [png()] } });
    fireEvent.click(await screen.findByRole("button", { name: "Save photo" }));
    expect(await screen.findByRole("alert")).toHaveTextContent("The file is not an image");
  });

  test("profile page uploads through the photo API", async () => {
    accountServices.fetchMe.mockResolvedValue({ user: { userId: 1, firstName: "Asha", lastName: "Rao", username: "asha", email: "a@x.org", photoUrl: null }, memberships: [], activeOrganisationId: null, mustChangePassword: false });
    resultServices.setPhoto.mockResolvedValue({ url: "/media/p.png" });
    renderAt(<ProfilePage />);
    fireEvent.change(await screen.findByLabelText("Choose photo file"), { target: { files: [png()] } });
    fireEvent.click(await screen.findByRole("button", { name: "Save photo" }));
    await waitFor(() => expect(resultServices.setPhoto).toHaveBeenCalled());
    expect(await screen.findByRole("button", { name: "Change photo" })).toBeInTheDocument();
    expect(JSON.parse(localStorage.getItem("user")).photoUrl).toBe("/media/p.png");
  });

  test("college profile removes the logo", async () => {
    setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "COLLEGE_ADMIN")], activeOrganisationId: 1 });
    orgServices.getProfile.mockResolvedValue({ id: 1, name: "Demo College", status: "ACTIVE", logoUrl: "/media/logo.png", createdAt: "2026-12-01T00:00:00Z" });
    resultServices.removeLogo.mockResolvedValue({ url: null });
    renderAt(<CollegeProfilePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Remove logo" }));
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Remove" }));
    await waitFor(() => expect(resultServices.removeLogo).toHaveBeenCalled());
    expect(await screen.findByRole("button", { name: "Upload logo" })).toBeInTheDocument();
  });
});

describe("Result card", () => {
  test("shows branding, student, exam, score, grade, Pass, verification code and a QR", () => {
    renderAt(<ResultCard card={card()} />);
    expect(screen.getByAltText("Demo College logo")).toHaveAttribute("src", "/media/logo.png");
    expect(screen.getByAltText("Asha Rao (student)")).toBeInTheDocument();
    ["Asha Rao", "R-101", "Physics", "Mixed Quiz", "Science > Physics", "#2", "Mr Teacher", "QM-7K3D-9XPA"].forEach((t) => expect(screen.getAllByText((_, el) => !!el && el.textContent === t).length).toBeGreaterThan(0));
    expect(screen.getByText("Published 2026-12-20")).toBeInTheDocument();
    expect(screen.getByText("42 / 50")).toBeInTheDocument();
    expect(screen.getByText("84%")).toBeInTheDocument();
    expect(screen.getByText("A")).toBeInTheDocument();
    expect(screen.getByText("Pass")).toBeInTheDocument();
    expect(screen.getByText("20 min 0 s")).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /QR code/ })).toBeInTheDocument();
  });

  test("hides the grade when the quiz does not show grades, uses the Quiz Master mark without a logo, and shows Fail", () => {
    renderAt(<ResultCard card={card({ showGrades: false, branding: { type: "PLATFORM", name: "Quiz Master", logoUrl: null }, score: { ...card().score, grade: null, passed: false } })} />);
    expect(screen.queryByText("Grade")).not.toBeInTheDocument();
    expect(screen.getByText("Fail")).toBeInTheDocument();
    expect(screen.getByAltText("Quiz Master logo")).toHaveAttribute("src", "/logo192.png");
  });

  test("staff preview: banner, no verification code and no QR", () => {
    renderAt(<ResultCard card={card({ state: "PREVIEW", verificationCode: null, verifyUrl: null })} />);
    expect(screen.getByRole("status")).toHaveTextContent("Preview");
    expect(screen.getByText(/No verification code until/)).toBeInTheDocument();
    expect(screen.queryByRole("img", { name: /QR code/ })).not.toBeInTheDocument();
  });

  const renderPage = (path = "/results/7") => renderAt(<Routes><Route path="/results/:attemptId" element={<ResultCardPage />} /></Routes>, path);

  test("Download PDF fetches the file as a blob (token in the header) and saves it", async () => {
    resultServices.card.mockResolvedValue(card());
    const blob = new Blob(["%PDF"]);
    resultServices.cardPdf.mockResolvedValue(blob);
    renderPage();
    fireEvent.click(await screen.findByRole("button", { name: "Download PDF" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalledWith(blob, "result-card-7.pdf"));
    expect(resultServices.cardPdf).toHaveBeenCalledWith("7");
    expect(screen.getByRole("button", { name: "Print" })).toBeInTheDocument();
  });

  test.each([
    ["RESULT_NOT_PUBLISHED", /has not been published yet/],
    ["RESULT_NOT_READY", /not been evaluated yet/],
  ])("shows a friendly message for %s", async (code, text) => {
    resultServices.card.mockRejectedValue(apiError(409, code, "raw server text"));
    renderPage();
    expect(await screen.findByRole("alert")).toHaveTextContent(text);
  });

  test("the error codes of certificates and the public check map to friendly text", () => {
    expect(resultMessage({ code: "NOT_PASSED" })).toMatch(/passed/);
    expect(resultMessage({ code: "ALREADY_ISSUED" })).toMatch(/already been issued/);
    expect(resultMessage({ code: "ATTEMPT_NOT_PUBLISHED" })).toMatch(/published/);
    expect(resultMessage({ status: 429, code: "RATE_LIMITED" })).toMatch(/wait a minute/);
  });
});

describe("Answer review", () => {
  const review = (mode, full) => ({
    attemptId: 7, quizTitle: "Mixed Quiz", reviewMode: mode, score: 5, maxScore: 10,
    questions: [{
      questionId: 1, position: 1, type: "MCQ_SINGLE", text: "Capital of France?", maxMarks: 5, marksAwarded: 5, answered: true,
      options: [{ id: 1, text: "Paris", selected: true, ...(full ? { correct: true } : {}) }, { id: 2, text: "Rome", selected: false, ...(full ? { correct: false } : {}) }],
      evaluatorComment: "Well done", ...(full ? { correct: true, explanation: "Paris is the capital." } : {}),
    }],
  });
  const renderReview = () => renderAt(<Routes><Route path="/results/:attemptId/review" element={<ReviewPage />} /></Routes>, "/results/7/review");

  test("MY_ANSWERS shows the student's answer, marks and comment, but no correct answers or explanation", async () => {
    resultServices.review.mockResolvedValue(review("MY_ANSWERS", false));
    renderReview();
    expect(await screen.findByText("Capital of France?")).toBeInTheDocument();
    expect(screen.getByText("Your answer")).toBeInTheDocument();
    expect(screen.getByText(/Well done/)).toBeInTheDocument();
    expect(screen.queryByText("Correct")).not.toBeInTheDocument();
    expect(screen.queryByText(/Explanation/)).not.toBeInTheDocument();
  });

  test("FULL also shows the correct options and the explanation", async () => {
    resultServices.review.mockResolvedValue(review("FULL", true));
    renderReview();
    expect(await screen.findByText(/Paris is the capital/)).toBeInTheDocument();
    expect(screen.getAllByText("Correct").length).toBeGreaterThan(0);
  });

  test("SCORE_ONLY (409 REVIEW_NOT_AVAILABLE) shows a message and a link to the result card", async () => {
    resultServices.review.mockRejectedValue(apiError(409, "REVIEW_NOT_AVAILABLE", "raw"));
    renderReview();
    expect(await screen.findByRole("alert")).toHaveTextContent(/turned off answer review/);
    expect(screen.getByRole("link", { name: "View result card" })).toHaveAttribute("href", "/results/7");
  });
});

describe("Quiz settings", () => {
  test("show grades and review mode are editable and travel in the request (defaults: on, FULL)", () => {
    const set = jest.fn();
    const form = formFromQuiz(null);
    expect(form.showGrades).toBe(true);
    expect(form.reviewMode).toBe("FULL");
    renderAt(<QuizSettingsTab form={form} set={set} errors={{}} kind="COLLEGE" disabled={false} />);
    fireEvent.click(screen.getByLabelText(/Show grades/));
    expect(set).toHaveBeenCalledWith({ showGrades: false });
    fireEvent.change(screen.getByLabelText("Answer review after results"), { target: { value: "SCORE_ONLY" } });
    expect(set).toHaveBeenCalledWith({ reviewMode: "SCORE_ONLY" });
    const req = toQuizRequest({ ...form, title: "Quiz", showGrades: false, reviewMode: "MY_ANSWERS" });
    expect(req.showGrades).toBe(false);
    expect(req.reviewMode).toBe("MY_ANSWERS");
    expect(formFromQuiz({ title: "Q", showGrades: false, reviewMode: "SCORE_ONLY" })).toMatchObject({ showGrades: false, reviewMode: "SCORE_ONLY" });
  });
});

describe("My results and certificates (student)", () => {
  test("a published result offers card, PDF, review and certificate; a held one does not", async () => {
    examServices.myAttempts.mockResolvedValue(page([
      { id: 7, quizId: 5, quizTitle: "Mixed Quiz", attemptNo: 1, status: "PUBLISHED", resultState: "PUBLISHED", result: { score: 42, maxScore: 50, passed: true }, percentage: 84, grade: "A", certificateId: 3, startedAt: "2026-12-19T10:00:00Z", submittedAt: "2026-12-19T10:20:00Z" },
      { id: 8, quizId: 6, quizTitle: "Held Quiz", attemptNo: 1, status: "EVALUATED", resultState: "RESULTS_HELD", result: null, startedAt: "2026-12-19T10:00:00Z", submittedAt: "2026-12-19T10:20:00Z" },
    ]));
    resultServices.cardPdf.mockResolvedValue(new Blob(["%PDF"]));
    resultServices.certificatePdf.mockResolvedValue(new Blob(["%PDF"]));
    renderAt(<><Where /><Routes><Route path="/quizResults" element={<UserQuizResultPage />} /><Route path="/results/:id" element={<div>card page</div>} /></Routes></>, "/quizResults");
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Mixed Quiz" }));
    expect(screen.getByRole("menuitem", { name: "Review answers of Mixed Quiz" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("menuitem", { name: "Download certificate of Mixed Quiz" }));
    await waitFor(() => expect(resultServices.certificatePdf).toHaveBeenCalledWith(3));
    expect(screen.queryByRole("button", { name: "Actions for Held Quiz" })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Mixed Quiz" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "View result card of Mixed Quiz" }));
    expect(await screen.findByText("card page")).toBeInTheDocument();
  });

  test("My certificates lists with status badges; a revoked certificate cannot be downloaded", async () => {
    resultServices.myCertificates.mockResolvedValue(page([
      { id: 1, quizTitle: "Algebra", ownerName: "Demo College", percentage: 90, grade: "A+", issuedAt: "2026-12-20T09:00:00Z", verificationCode: "QM-AAAA-BBBB", status: "ISSUED" },
      { id: 2, quizTitle: "Geometry", ownerName: "Demo College", percentage: 60, issuedAt: "2026-12-21T09:00:00Z", verificationCode: "QM-CCCC-DDDD", status: "REVOKED" },
    ]));
    resultServices.certificatePdf.mockResolvedValue(new Blob(["%PDF"]));
    renderAt(<MyCertificatesPage />);
    expect(await screen.findByText("Algebra")).toBeInTheDocument();
    expect(screen.getAllByText("Issued").length).toBeGreaterThan(1);
    expect(screen.getByText("Revoked")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Grid" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for the certificate of Geometry" }));
    expect(screen.queryByRole("menuitem", { name: /Download certificate of Geometry/ })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for the certificate of Algebra" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Download certificate of Algebra" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalledWith(expect.anything(), "certificate-1.pdf"));
  });
});

describe("Staff attempts: summary, CSV and certificates", () => {
  const row = (id, o = {}) => ({
    id, attemptNo: 1, student: { userId: id + 10, name: `Student ${id}`, username: `s${id}`, registrationNo: null }, status: "PUBLISHED", startedAt: "2026-12-19T10:00:00Z",
    submittedAt: "2026-12-19T10:20:00Z", score: 8, maxScore: 10, pendingCount: 0, passed: true, integrityCount: 0, percentage: 80, grade: "A", certificateId: null, ...o,
  });
  const summary = { count: 4, published: 3, held: 1, averageScore: 6, averagePercentage: 60, highestScore: 9, lowestScore: 2, highestPercentage: 90, lowestPercentage: 20, passed: 3, failed: 1, passRate: 75, gradeDistribution: [{ grade: "A", count: 2 }, { grade: "F", count: 1 }], averageTimeSeconds: 600 };
  const renderTab = () => renderAt(<Routes><Route path="/m/:id" element={<QuizAttemptsTab quizId={5} />} /><Route path="/manage/students/:u/results" element={<div>history page</div>} /></Routes>, "/m/5");
  beforeEach(() => {
    setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "TEACHER")], activeOrganisationId: 1 });
    resultServices.summary.mockResolvedValue(summary);
  });

  test("summary strip shows the figures and Export CSV downloads the file", async () => {
    attemptServices.list.mockResolvedValue(page([row(1)]));
    resultServices.resultsCsv.mockResolvedValue(new Blob(["a,b"]));
    renderTab();
    expect(await screen.findByText("Pass rate")).toBeInTheDocument();
    expect(screen.getByText("75%")).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /A: 2, F: 1/ })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Export CSV" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalledWith(expect.anything(), "quiz-5-results.csv"));
  });

  test("issue single certificate asks to confirm, then calls the API", async () => {
    attemptServices.list.mockResolvedValue(page([row(1)]));
    resultServices.issueCertificate.mockResolvedValue({ id: 9 });
    renderTab();
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Student 1" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Issue certificate to Student 1" }));
    expect(resultServices.issueCertificate).not.toHaveBeenCalled();
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Issue certificate" }));
    await waitFor(() => expect(resultServices.issueCertificate).toHaveBeenCalledWith(1));
  });

  test("a certificate is only offered for passed, published attempts without one; revoke only where one exists", async () => {
    attemptServices.list.mockResolvedValue(page([row(2, { passed: false }), row(3, { certificateId: 4 })]));
    renderTab();
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Student 2" }));
    expect(screen.queryByRole("menuitem", { name: /Issue certificate/ })).not.toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: /Revoke certificate/ })).not.toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Student 3" }));
    expect(screen.getByRole("menuitem", { name: "Revoke certificate of Student 3" })).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: /Issue certificate/ })).not.toBeInTheDocument();
  });

  test("revoke needs a reason before the API is called", async () => {
    attemptServices.list.mockResolvedValue(page([row(3, { certificateId: 4 })]));
    resultServices.revokeCertificate.mockResolvedValue({ id: 4, status: "REVOKED" });
    renderTab();
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Student 3" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Revoke certificate of Student 3" }));
    const dialog = screen.getByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Revoke certificate" }));
    expect(await within(dialog).findByText("Give a reason.")).toBeInTheDocument();
    expect(resultServices.revokeCertificate).not.toHaveBeenCalled();
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "Issued by mistake" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Revoke certificate" }));
    await waitFor(() => expect(resultServices.revokeCertificate).toHaveBeenCalledWith(4, "Issued by mistake"));
  });

  test("bulk issue sends the selected eligible attempts and lists the skipped ones with the reason", async () => {
    attemptServices.list.mockResolvedValue(page([row(1), row(2)]));
    resultServices.issueCertificates.mockResolvedValue({ issued: 1, skippedCount: 1, skipped: [{ attemptId: 2, reason: "ALREADY_ISSUED" }] });
    renderTab();
    fireEvent.click(await screen.findByLabelText("Select Student 1"));
    fireEvent.click(screen.getByLabelText("Select Student 2"));
    fireEvent.click(screen.getByRole("button", { name: "Issue certificates (2)" }));
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Issue certificates" }));
    await waitFor(() => expect(resultServices.issueCertificates).toHaveBeenCalledWith(5, [1, 2]));
    expect(await screen.findByText(/1 certificate issued, 1 skipped/)).toBeInTheDocument();
    expect(screen.getByText(/Student 2: Already has a certificate/)).toBeInTheDocument();
  });

  test("the attempt menu leads to the student's result history", async () => {
    attemptServices.list.mockResolvedValue(page([row(1)]));
    renderTab();
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Student 1" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Results of Student 1" }));
    expect(await screen.findByText("history page")).toBeInTheDocument();
  });

  test("student results page lists attempts and loads more with the cursor", async () => {
    resultServices.studentResults
      .mockResolvedValueOnce(page([{ attemptId: 1, quizTitle: "Algebra", attemptNo: 1, status: "PUBLISHED", score: 8, maxScore: 10, percentage: 80, grade: "A", passed: true, submittedAt: "2026-12-19T10:20:00Z", certificateId: 2 }], 1))
      .mockResolvedValueOnce(page([{ attemptId: 2, quizTitle: "Geometry", attemptNo: 1, status: "EVALUATED", score: 3, maxScore: 10, percentage: 30, grade: "F", passed: false, submittedAt: "2026-12-19T10:20:00Z", certificateId: null }]));
    renderAt(<Routes><Route path="/manage/students/:userId/results" element={<StudentResultsPage />} /></Routes>, "/manage/students/11/results");
    expect(await screen.findByText("Algebra")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /load more/i }));
    expect(await screen.findByText("Geometry")).toBeInTheDocument();
    expect(resultServices.studentResults).toHaveBeenLastCalledWith("11", expect.objectContaining({ cursor: 1 }));
  });
});

describe("Grade scale editor", () => {
  const scale = { bands: [{ grade: "A", minPercent: 80 }, { grade: "B", minPercent: 50 }, { grade: "F", minPercent: 0 }], usingDefault: false, updatedAt: "2026-12-19T00:00:00Z" };
  beforeEach(() => setSession({ roles: ["USER"], memberships: [membership(1, "Demo College", "COLLEGE_ADMIN")], activeOrganisationId: 1 }));

  test("validateBands checks length, duplicates, order and the last band", () => {
    expect(validateBands([{ grade: "A", minPercent: "90" }, { grade: "a", minPercent: "95" }])).toMatchObject({ "bands[1].grade": expect.any(String), "bands[1].minPercent": expect.any(String) });
    expect(validateBands([{ grade: "ABCDEF", minPercent: "50" }])).toMatchObject({ "bands[0].grade": expect.any(String), "bands[0].minPercent": "The last grade must start at 0" });
    expect(validateBands([{ grade: "A", minPercent: "50" }, { grade: "F", minPercent: "0" }])).toEqual({});
  });

  test("shows field errors before saving and does not call the API", async () => {
    resultServices.getGradeScale.mockResolvedValue(scale);
    renderAt(<GradeScalePage />);
    fireEvent.change(await screen.findByLabelText("Grade 2"), { target: { value: "" } });
    fireEvent.change(screen.getByLabelText("Minimum percentage for grade 3"), { target: { value: "10" } });
    fireEvent.click(screen.getByRole("button", { name: "Save grade scale" }));
    expect(await screen.findByText("Enter the grade")).toBeInTheDocument();
    expect(screen.getByText("The last grade must start at 0")).toBeInTheDocument();
    expect(resultServices.saveGradeScale).not.toHaveBeenCalled();
  });

  test("shows the server's bands[i] errors next to the right field", async () => {
    resultServices.getGradeScale.mockResolvedValue(scale);
    resultServices.saveGradeScale.mockRejectedValue(apiError(400, "VALIDATION_FAILED", "Check the form", { "bands[0].grade": "Each grade can be used once", "bands[1].minPercent": "Must be lower than the grade above" }));
    renderAt(<GradeScalePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Save grade scale" }));
    expect(await screen.findByText("Each grade can be used once")).toBeInTheDocument();
    expect(screen.getByText("Must be lower than the grade above")).toBeInTheDocument();
    expect(resultServices.saveGradeScale).toHaveBeenCalledWith([{ grade: "A", minPercent: 80 }, { grade: "B", minPercent: 50 }, { grade: "F", minPercent: 0 }]);
  });

  test("reset to default asks first, then calls DELETE and shows the platform default", async () => {
    resultServices.getGradeScale.mockResolvedValue(scale);
    resultServices.resetGradeScale.mockResolvedValue({ bands: [{ grade: "A+", minPercent: 90 }, { grade: "F", minPercent: 0 }], usingDefault: true });
    renderAt(<GradeScalePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Reset to default" }));
    expect(resultServices.resetGradeScale).not.toHaveBeenCalled();
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Reset" }));
    await waitFor(() => expect(screen.getByLabelText("Grade 1")).toHaveValue("A+"));
    expect(screen.queryByRole("button", { name: "Reset to default" })).not.toBeInTheDocument();
  });

  test("the platform admin edits the platform default, with no reset", async () => {
    setSession({ roles: ["ADMIN"] });
    resultServices.getDefaultGradeScale.mockResolvedValue({ ...scale, usingDefault: false });
    resultServices.saveDefaultGradeScale.mockResolvedValue(scale);
    renderAt(<GradeScalePage />);
    fireEvent.click(await screen.findByRole("button", { name: "Save grade scale" }));
    await waitFor(() => expect(resultServices.saveDefaultGradeScale).toHaveBeenCalled());
    expect(resultServices.getGradeScale).not.toHaveBeenCalled();
    expect(screen.queryByRole("button", { name: "Reset to default" })).not.toBeInTheDocument();
  });
});

describe("Public verification page", () => {
  const renderVerify = (path) => renderAt(<><Where /><Routes><Route path="/verify" element={<VerifyPage />} /><Route path="/verify/:code" element={<VerifyPage />} /></Routes></>, path);
  const data = { kind: "RESULT", status: "VALID", studentName: "Asha Rao", quizTitle: "Mixed Quiz", ownerName: "Demo College", result: "Pass", grade: "A", percentage: 84, date: "2026-12-20" };

  test("a valid code shows the safe details without a login", async () => {
    localStorage.clear();
    resultServices.verify.mockResolvedValue(data);
    renderVerify("/verify/QM-7K3D-9XPA");
    expect(await screen.findByText("This result card is genuine.")).toBeInTheDocument();
    expect(screen.getByText("Asha Rao")).toBeInTheDocument();
    expect(screen.getByText("2026-12-20")).toBeInTheDocument();
    expect(resultServices.verify).toHaveBeenCalledWith("QM-7K3D-9XPA");
  });

  test("a revoked certificate is shown as revoked", async () => {
    resultServices.verify.mockResolvedValue({ ...data, kind: "CERTIFICATE", status: "REVOKED" });
    renderVerify("/verify/QM-7K3D-9XPA");
    expect(await screen.findByText(/certificate has been revoked/)).toBeInTheDocument();
  });

  test("404 and 429 have their own messages", async () => {
    resultServices.verify.mockRejectedValueOnce(apiError(404, "NOT_FOUND", "x"));
    const { unmount } = renderVerify("/verify/NOPE");
    expect(await screen.findByRole("alert")).toHaveTextContent(/No result or certificate matches/);
    unmount();
    resultServices.verify.mockRejectedValueOnce(apiError(429, "RATE_LIMITED", "x"));
    renderVerify("/verify/QM-1");
    expect(await screen.findByRole("alert")).toHaveTextContent(/Please wait a minute/);
  });

  test("the entry form needs a code, then opens /verify/<code>", async () => {
    localStorage.clear();
    resultServices.verify.mockResolvedValue(data);
    renderVerify("/verify");
    fireEvent.click(screen.getByRole("button", { name: "Verify" }));
    expect(screen.getByRole("alert")).toHaveTextContent(/Enter the verification code/);
    fireEvent.change(screen.getByLabelText(/Verification code/), { target: { value: "qm-7k3d-9xpa" } });
    fireEvent.click(screen.getByRole("button", { name: "Verify" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/verify/QM-7K3D-9XPA"));
    expect(await screen.findByText("This result card is genuine.")).toBeInTheDocument();
  });
});
