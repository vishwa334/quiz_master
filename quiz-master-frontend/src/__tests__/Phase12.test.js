import React from "react";
import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import { Route, Routes, useLocation } from "react-router-dom";
import StudioListPage from "../pages/learning/StudioListPage";
import StudioEditorPage from "../pages/learning/StudioEditorPage";
import AdminLearningReviewPage from "../pages/learning/AdminLearningReviewPage";
import AdminLearningItemsPage from "../pages/learning/AdminLearningItemsPage";
import AdminLearningSettingsPage from "../pages/learning/AdminLearningSettingsPage";
import LearnHubPage from "../pages/learning/LearnHubPage";
import LearnListPage from "../pages/learning/LearnListPage";
import LearnDetailPage from "../pages/learning/LearnDetailPage";
import MemberLearningPage from "../pages/learning/MemberLearningPage";
import HomePage from "../pages/public/HomePage";
import { navFor } from "../components/ui/AppShell";
import { PUBLIC_LINKS } from "../components/ui/PublicNavbar";
import learningServices from "../services/learningServices";
import quizManageServices from "../services/quizManageServices";
import axios from "axios";
import { clearSiteContentCache } from "../content/useSiteContent";
import { cleanHtml, checkPdf, visibilityFor, can } from "../lib/learningRules";
import { saveBlob } from "../lib/download";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("axios");
jest.mock("../services/learningServices");
jest.mock("../services/quizManageServices");
jest.mock("../lib/download");

const apiError = (status, code, message = "x") => Object.assign(new Error(message), { api: { status, code, message, fields: {}, data: {} } });
const Where = () => <p data-testid="where">{useLocation().pathname}</p>;

const item = (o = {}) => ({
  id: 5, kind: "TUTORIAL", ownerType: "COLLEGE", ownerName: "Alpha College", authorName: "Asha Rao", title: "Intro to Java", slug: "intro-to-java", summary: "Basics", bodyHtml: "<p>Hello</p>",
  videoUrl: null, categoryId: null, categoryTitle: null, tags: [], coverUrl: null, visibility: "COLLEGE", departments: [], relatedQuizzes: [], status: "DRAFT",
  reviewNote: null, takenDownReason: null, viewCount: 0, downloadCount: 0, file: null, pendingRevision: null, revisionRejectedNote: null, needsReview: false,
  allowedVisibility: ["COLLEGE", "DEPARTMENT"], allowedActions: ["EDIT", "PUBLISH", "ARCHIVE", "DELETE"], publicPath: "/learn/tutorial/intro-to-java", createdAt: "2026-12-18T10:00:00Z", updatedAt: "2026-12-19T10:00:00Z", ...o,
});
const card = (o = {}) => ({
  id: 11, kind: "TUTORIAL", slug: "intro-to-java", title: "Intro to Java", summary: "Basics", categoryId: 1, categoryTitle: "Programming", tags: ["java"], coverUrl: null,
  readingMinutes: 4, visibility: "PUBLIC", ownerName: "Alpha College", authorName: "Asha", publishedAt: "2026-12-18T10:00:00Z", viewCount: 12, downloadCount: 0,
  path: "/learn/tutorial/intro-to-java", ...o,
});

let realLocation;
beforeEach(() => {
  localStorage.clear();
  clearSiteContentCache();
  jest.resetAllMocks();
  quizManageServices.categoryTree.mockResolvedValue([]);
  quizManageServices.listQuizzes.mockResolvedValue({ items: [], nextCursor: null });
  learningServices.home.mockResolvedValue({ categories: [], latestTutorials: [], latestBlogs: [], popularNotes: [] });
  axios.get.mockRejectedValue(new Error("down"));
  realLocation = window.location;
});
afterEach(() => { window.location = realLocation; });

const asStaff = (role, extra = {}) => setSession({ roles: ["USER"], memberships: [{ ...membership(1, "Alpha", role), ...extra }], activeOrganisationId: 1 });
const asCreator = () => setSession({ roles: ["USER"], memberships: [{ ...membership(1, "My space", "CREATOR"), organisationType: "INDIVIDUAL" }], activeOrganisationId: 1 });
const asAdmin = () => setSession({ roles: ["ADMIN", "USER"] });

describe("rules", () => {
  test("rendered HTML is cleaned: no scripts, handlers, javascript links or iframes", () => {
    const dirty = '<p onclick="x()">Hi</p><script>alert(1)</script><a href="javascript:alert(1)">bad</a><a href="https://ok.test">ok</a><iframe src="https://evil.test"></iframe><img src="x" onerror="alert(1)">';
    const out = cleanHtml(dirty);
    expect(out).not.toMatch(/script|onclick|onerror|javascript:|iframe/i);
    expect(out).toContain("https://ok.test");
    expect(out).toContain('rel="nofollow noopener noreferrer"');
  });
  test("visibility options per role and PDF checks", () => {
    expect(visibilityFor("CREATOR")).toEqual(["PUBLIC"]);
    expect(visibilityFor("PLATFORM_ADMIN")).toEqual(["PUBLIC"]);
    expect(visibilityFor("COLLEGE_ADMIN")).toEqual(["COLLEGE", "DEPARTMENT"]);
    expect(visibilityFor("TEACHER")).toEqual(["DEPARTMENT"]);
    expect(checkPdf({ name: "a.txt", type: "text/plain", size: 10 })).toMatch(/PDF/);
    expect(checkPdf({ name: "a.pdf", type: "application/pdf", size: 21 * 1024 * 1024 })).toMatch(/20 MB/);
    expect(checkPdf({ name: "a.pdf", type: "application/pdf", size: 1000 })).toBeNull();
    expect(can(item(), "PUBLISH")).toBe(true);
  });
  test("every role has the learning entries in its menu", () => {
    expect(navFor("PLATFORM_ADMIN").map((n) => n.to)).toEqual(expect.arrayContaining(["/admin/learning/review", "/admin/learning", "/admin/learning/settings", "/studio/learning", "/learning"]));
    ["COLLEGE_ADMIN", "TEACHER", "CREATOR"].forEach((r) => expect(navFor(r).map((n) => n.to)).toEqual(expect.arrayContaining(["/studio/learning", "/learning"])));
    ["STUDENT", "PARTICIPANT"].forEach((r) => {
      expect(navFor(r).map((n) => n.to)).toContain("/learning");
      expect(navFor(r).map((n) => n.to)).not.toContain("/studio/learning");
    });
    expect(PUBLIC_LINKS.map((l) => l.to)).toContain("/learn");
  });
});

describe("author studio list", () => {
  test("lists items with status and runs a row action", async () => {
    asStaff("COLLEGE_ADMIN");
    learningServices.list.mockResolvedValue({ items: [item(), item({ id: 6, title: "Notes on SQL", kind: "NOTE", status: "PUBLISHED", allowedActions: ["EDIT", "UNPUBLISH", "ARCHIVE"] })], nextCursor: null });
    learningServices.publish.mockResolvedValue(item({ status: "PUBLISHED" }));
    renderAt(<StudioListPage />, "/studio/learning");
    expect(await screen.findByRole("link", { name: "Intro to Java" })).toBeInTheDocument();
    expect(screen.getByText("Notes on SQL")).toBeInTheDocument();
    expect(screen.getByRole("group", { name: "View" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Intro to Java" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Publish" }));
    await waitFor(() => expect(learningServices.publish).toHaveBeenCalledWith(5));
    await waitFor(() => expect(learningServices.list.mock.calls.length).toBeGreaterThan(1)); // reloaded
  });

  test("filters go to the server", async () => {
    asStaff("TEACHER");
    learningServices.list.mockResolvedValue({ items: [], nextCursor: null });
    renderAt(<StudioListPage />, "/studio/learning");
    await screen.findByText("No learning content yet");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "IN_REVIEW" } });
    fireEvent.change(screen.getByLabelText("Type"), { target: { value: "NOTE" } });
    await waitFor(() => expect(learningServices.list).toHaveBeenLastCalledWith(expect.objectContaining({ status: "IN_REVIEW", kind: "NOTE" })));
  });

  test("load more follows the cursor", async () => {
    asStaff("COLLEGE_ADMIN");
    learningServices.list.mockResolvedValueOnce({ items: [item()], nextCursor: 5 }).mockResolvedValueOnce({ items: [item({ id: 4, title: "Older one" })], nextCursor: null });
    renderAt(<StudioListPage />, "/studio/learning");
    fireEvent.click(await screen.findByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Older one")).toBeInTheDocument();
    expect(learningServices.list).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: 5 }));
  });
});

describe("editor", () => {
  const renderEditor = (path = "/studio/learning/new?kind=TUTORIAL") =>
    renderAt(<><Routes><Route path="/studio/learning/new" element={<StudioEditorPage />} /><Route path="/studio/learning/:id" element={<StudioEditorPage />} /></Routes><Where /></>, path);

  test("creator: public only, rich text for a tutorial, creates a draft and moves to its page", async () => {
    asCreator();
    learningServices.create.mockResolvedValue(item({ id: 9, visibility: "PUBLIC", needsReview: true, allowedVisibility: ["PUBLIC"] }));
    renderEditor();
    expect(await screen.findByRole("textbox", { name: "Content" })).toBeInTheDocument();
    expect(screen.queryByLabelText("Who can read it")).not.toBeInTheDocument();
    expect(screen.getByText("Public")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(await screen.findByText("Give it a title.")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Title/), { target: { value: "My first tutorial" } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(learningServices.create).toHaveBeenCalledWith(expect.objectContaining({ kind: "TUTORIAL", title: "My first tutorial", visibility: "PUBLIC" })));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/studio/learning/9"));
  });

  test("college admin chooses between college and departments; departments need a choice", async () => {
    asStaff("COLLEGE_ADMIN");
    jest.spyOn(require("../services/orgServices").default, "listDepartments").mockResolvedValue({ items: [{ id: 3, name: "Physics", status: "ACTIVE" }], nextCursor: null });
    learningServices.create.mockResolvedValue(item({ id: 9 }));
    renderEditor();
    const vis = await screen.findByLabelText("Who can read it");
    expect(within(vis).getAllByRole("option").map((o) => o.value)).toEqual(["COLLEGE", "DEPARTMENT"]);
    fireEvent.change(screen.getByLabelText(/Title/), { target: { value: "Lab safety" } });
    fireEvent.change(vis, { target: { value: "DEPARTMENT" } });
    fireEvent.click(await screen.findByLabelText("Physics"));
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    await waitFor(() => expect(learningServices.create).toHaveBeenCalledWith(expect.objectContaining({ visibility: "DEPARTMENT", departmentIds: [3] })));
  });

  test("teacher: department only, picks from own departments", async () => {
    asStaff("TEACHER", { departments: [{ id: 7, name: "Chemistry" }] });
    renderEditor();
    expect(await screen.findByRole("group", { name: /Departments/ })).toBeInTheDocument();
    expect(screen.getByLabelText("Chemistry")).toBeInTheDocument();
    expect(screen.queryByLabelText("Who can read it")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Title/), { target: { value: "Reaction rates" } });
    fireEvent.click(screen.getByRole("button", { name: "Save draft" }));
    expect(await screen.findByText("Choose at least one department.")).toBeInTheDocument();
    expect(learningServices.create).not.toHaveBeenCalled();
  });

  test("a note has no rich text; the PDF comes after the first save", async () => {
    asCreator();
    renderEditor("/studio/learning/new?kind=NOTE");
    await screen.findByLabelText(/Title/);
    expect(screen.queryByRole("textbox", { name: "Content" })).not.toBeInTheDocument();
    expect(screen.getByText(/Save the draft to add a cover image and the PDF/)).toBeInTheDocument();
  });

  test("a note shows the PDF file and uploads a replacement with progress", async () => {
    asCreator();
    const note = item({ id: 8, kind: "NOTE", visibility: "PUBLIC", allowedVisibility: ["PUBLIC"], file: { originalName: "algebra.pdf", sizeBytes: 2048, pageCount: 3, uploadedAt: "2026-12-18T10:00:00Z", replacedCount: 1, thumbnailUrl: null }, allowedActions: ["EDIT", "UPLOAD_FILE", "SUBMIT", "ARCHIVE"] });
    learningServices.get.mockResolvedValue(note);
    learningServices.uploadFile.mockImplementation(async (id, file, onProgress) => { onProgress(40); return { ...note, file: { ...note.file, originalName: "algebra-v2.pdf", replacedCount: 2 } }; });
    renderEditor("/studio/learning/8");
    expect(await screen.findByText("algebra.pdf")).toBeInTheDocument();
    const bad = new File(["x"], "pic.png", { type: "image/png" });
    fireEvent.change(screen.getByLabelText("Choose PDF file"), { target: { files: [bad] } });
    expect(await screen.findByText(/Only PDF files/)).toBeInTheDocument();
    const good = new File(["%PDF-1.4"], "algebra-v2.pdf", { type: "application/pdf" });
    fireEvent.change(screen.getByLabelText("Choose PDF file"), { target: { files: [good] } });
    expect(await screen.findByText("algebra-v2.pdf")).toBeInTheDocument();
    expect(learningServices.uploadFile).toHaveBeenCalledWith(8, good, expect.any(Function));
  });

  test("Submit for review saves first, then submits", async () => {
    asCreator();
    const draftItem = item({ visibility: "PUBLIC", allowedVisibility: ["PUBLIC"], needsReview: true, allowedActions: ["EDIT", "SUBMIT", "ARCHIVE", "DELETE"] });
    learningServices.get.mockResolvedValue(draftItem);
    learningServices.save.mockResolvedValue(draftItem);
    learningServices.submit.mockResolvedValue({ ...draftItem, status: "IN_REVIEW", allowedActions: ["WITHDRAW"] });
    renderEditor("/studio/learning/5");
    fireEvent.click(await screen.findByRole("button", { name: "Submit for review" }));
    await waitFor(() => expect(learningServices.submit).toHaveBeenCalledWith(5));
    expect(learningServices.save).toHaveBeenCalled();
    expect(await screen.findByText("Waiting for review")).toBeInTheDocument();
  });

  test("Publish on content that needs review shows the friendly message", async () => {
    asStaff("COLLEGE_ADMIN");
    const it = item();
    learningServices.get.mockResolvedValue(it);
    learningServices.save.mockResolvedValue(it);
    learningServices.publish.mockRejectedValue(apiError(409, "REVIEW_REQUIRED"));
    renderEditor("/studio/learning/5");
    fireEvent.click(await screen.findByRole("button", { name: "Publish" }));
    expect(await screen.findByText(/needs the platform admin's review/)).toBeInTheDocument();
  });

  test("rejection and take-down reasons show as banners", async () => {
    asCreator();
    learningServices.get.mockResolvedValue(item({ status: "REJECTED", reviewNote: "Please add examples", allowedActions: ["EDIT", "MOVE_TO_DRAFT"] }));
    renderEditor("/studio/learning/5");
    expect(await screen.findByText("Rejected by the reviewer")).toBeInTheDocument();
    expect(screen.getByText("Please add examples")).toBeInTheDocument();
  });

  test("a published item with pending changes shows the banner and can discard them", async () => {
    asCreator();
    const live = item({ status: "PUBLISHED", visibility: "PUBLIC", pendingRevision: { id: 2, title: "New title", submittedAt: "2026-12-19T09:00:00Z" }, allowedActions: ["EDIT", "UNPUBLISH", "DISCARD_REVISION", "ARCHIVE"] });
    learningServices.get.mockResolvedValue(live);
    learningServices.discardRevision.mockResolvedValue({ ...live, pendingRevision: null });
    renderEditor("/studio/learning/5");
    expect(await screen.findByText("Pending changes under review")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Discard changes" }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Discard changes" }));
    await waitFor(() => expect(learningServices.discardRevision).toHaveBeenCalledWith(5));
    await waitFor(() => expect(screen.queryByText("Pending changes under review")).not.toBeInTheDocument());
  });

  test("the preview tab cleans the body", async () => {
    asCreator();
    learningServices.get.mockResolvedValue(item({ bodyHtml: '<p>Safe</p><script>alert(1)</script><img src=x onerror="alert(1)">', visibility: "PUBLIC", allowedVisibility: ["PUBLIC"] }));
    renderEditor("/studio/learning/5");
    await screen.findByLabelText(/Title/);
    fireEvent.click(screen.getByRole("tab", { name: "Preview" }));
    const preview = await screen.findByRole("article", { name: "Preview" });
    expect(within(preview).getByText("Safe")).toBeInTheDocument();
    expect(preview.innerHTML).not.toMatch(/script|onerror/i);
  });
});

describe("admin", () => {
  const row = (o = {}) => ({ itemId: 5, revisionId: null, type: "NEW", kind: "TUTORIAL", title: "Creator tutorial", ownerName: "Ravi", authorName: "Ravi K", visibility: "PUBLIC", submittedAt: "2026-12-18T10:00:00Z", ...o });

  test("review queue: approve and reject with a required reason", async () => {
    asAdmin();
    learningServices.reviewQueue.mockResolvedValue({ items: [row(), row({ itemId: 6, revisionId: 3, title: "Edited blog", kind: "BLOG" })], nextCursor: null });
    learningServices.approve.mockResolvedValue(item());
    learningServices.reject.mockResolvedValue(item());
    renderAt(<AdminLearningReviewPage />, "/admin/learning/review");
    expect(await screen.findByText("Creator tutorial")).toBeInTheDocument();
    expect(screen.getByText("Edit of live item")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Creator tutorial" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Approve" }));
    await waitFor(() => expect(learningServices.approve).toHaveBeenCalledWith(5));
    fireEvent.click(screen.getByRole("button", { name: "Actions for Edited blog" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Reject" }));
    fireEvent.click(await screen.findByRole("button", { name: "Reject" }));
    expect(await screen.findByText("Give a reason.")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/Reason/), { target: { value: "Needs sources" } });
    fireEvent.click(screen.getByRole("button", { name: "Reject" }));
    await waitFor(() => expect(learningServices.reject).toHaveBeenCalledWith(6, "Needs sources"));
  });

  test("review queue: preview shows the content cleaned", async () => {
    asAdmin();
    learningServices.reviewQueue.mockResolvedValue({ items: [row()], nextCursor: null });
    learningServices.adminGet.mockResolvedValue(item({ bodyHtml: "<p>Body text</p><script>x</script>", status: "IN_REVIEW", allowedActions: ["APPROVE", "REJECT", "TAKE_DOWN"] }));
    renderAt(<AdminLearningReviewPage />, "/admin/learning/review");
    fireEvent.click(await screen.findByRole("button", { name: "Creator tutorial" }));
    expect(await screen.findByText("Body text")).toBeInTheDocument();
    expect(within(screen.getByRole("dialog")).getByRole("button", { name: "Approve" })).toBeInTheDocument();
    expect(screen.getByRole("dialog").innerHTML).not.toMatch(/<script/i);
  });

  test("all items: take down needs a reason; restore is offered for taken down items", async () => {
    asAdmin();
    learningServices.adminList.mockResolvedValue({ items: [item({ status: "PUBLISHED", allowedActions: ["TAKE_DOWN"] }), item({ id: 6, title: "Gone", status: "TAKEN_DOWN", allowedActions: ["RESTORE"] })], nextCursor: null });
    learningServices.takeDown.mockResolvedValue(item());
    learningServices.restore.mockResolvedValue(item());
    renderAt(<AdminLearningItemsPage />, "/admin/learning");
    await screen.findByText("Gone");
    fireEvent.click(screen.getByRole("button", { name: "Actions for Gone" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Restore" }));
    await waitFor(() => expect(learningServices.restore).toHaveBeenCalledWith(6));
    fireEvent.click(screen.getByRole("button", { name: "Actions for Intro to Java" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Take down" }));
    fireEvent.change(await screen.findByLabelText(/Reason/), { target: { value: "Copyright" } });
    fireEvent.click(screen.getByRole("button", { name: "Take down" }));
    await waitFor(() => expect(learningServices.takeDown).toHaveBeenCalledWith(5, "Copyright"));
  });

  test("settings load and save", async () => {
    asAdmin();
    learningServices.getSettings.mockResolvedValue({ requireReviewForPublic: true, requireLoginForNoteDownload: false, learningNoteMaxMb: 20, collegeMediaQuotaMb: 500 });
    learningServices.saveSettings.mockImplementation(async (b) => b);
    renderAt(<AdminLearningSettingsPage />, "/admin/learning/settings");
    const login = await screen.findByLabelText(/Require login to download/);
    fireEvent.click(login);
    fireEvent.change(screen.getByLabelText(/Largest PDF note/), { target: { value: "30" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    await waitFor(() => expect(learningServices.saveSettings).toHaveBeenCalledWith({ requireReviewForPublic: true, requireLoginForNoteDownload: true, learningNoteMaxMb: 30, collegeMediaQuotaMb: 500 }));
  });
});

describe("public reading", () => {
  test("hub shows categories, rows and a search that goes to the list", async () => {
    learningServices.home.mockResolvedValue({
      categories: [{ id: 1, title: "Programming", parentId: null, count: 3 }],
      latestTutorials: [card()], latestBlogs: [card({ id: 12, kind: "BLOG", title: "Study tips", path: "/learn/blog/study-tips" })], popularNotes: [card({ id: 13, kind: "NOTE", title: "SQL cheatsheet", path: "/learn/note/sql", pageCount: 5, sizeBytes: 2048, downloadCount: 9 })],
    });
    renderAt(<><LearnHubPage /><Where /></>, "/learn");
    expect(await screen.findByRole("link", { name: /Programming/ })).toHaveAttribute("href", "/learn/all?category=1");
    expect(screen.getByRole("link", { name: "Read Intro to Java" })).toHaveAttribute("href", "/learn/tutorial/intro-to-java");
    expect(screen.getByText("Study tips")).toBeInTheDocument();
    expect(screen.getByText("5 pages")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Search"), { target: { value: "java" } });
    fireEvent.click(screen.getByRole("button", { name: "Search" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/learn/all"));
  });

  test("a kind list has Grid and Table, filters and cursor paging", async () => {
    learningServices.publicList.mockResolvedValueOnce({ items: [card()], nextCursor: "abc" }).mockResolvedValueOnce({ items: [card({ id: 14, title: "Second page item", slug: "s" })], nextCursor: null });
    renderAt(<LearnListPage kindWord="tutorials" />, "/learn/tutorials");
    expect(await screen.findByText("Intro to Java")).toBeInTheDocument();
    expect(learningServices.publicList).toHaveBeenCalledWith(expect.objectContaining({ kind: "tutorial", sort: "latest" }));
    expect(screen.getByRole("group", { name: "View" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Table" }));
    expect(await screen.findByRole("table")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Second page item")).toBeInTheDocument();
    expect(learningServices.publicList).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: "abc" }));
    fireEvent.change(screen.getByLabelText("Sort by"), { target: { value: "popular" } });
    await waitFor(() => expect(learningServices.publicList).toHaveBeenLastCalledWith(expect.objectContaining({ sort: "popular" })));
  });

  test("detail page: cleaned body, related quiz, share link", async () => {
    learningServices.detail.mockResolvedValue({
      card: card(), bodyHtml: '<h2>Part 1</h2><p>Text</p><script>alert(1)</script><a href="javascript:alert(1)">x</a>', videoUrl: "https://www.youtube.com/embed/abc123",
      relatedQuizzes: [{ id: 2, title: "Java quiz", slug: "java-quiz" }], downloadUrl: null, shareUrl: "https://qm.test/learn/tutorial/intro-to-java",
    });
    const { container } = renderAt(<Routes><Route path="/learn/:kind/:slug" element={<LearnDetailPage />} /></Routes>, "/learn/tutorial/intro-to-java");
    expect(await screen.findByRole("heading", { level: 1, name: "Intro to Java" })).toBeInTheDocument();
    expect(learningServices.detail).toHaveBeenCalledWith("tutorial", "intro-to-java");
    expect(screen.getByText("Part 1")).toBeInTheDocument();
    expect(container.innerHTML).not.toMatch(/<script|javascript:/i);
    expect(screen.getByRole("link", { name: "View quiz Java quiz" })).toHaveAttribute("href", "/quiz/java-quiz");
    expect(screen.getByLabelText("Link to share")).toHaveValue("https://qm.test/learn/tutorial/intro-to-java");
    expect(screen.getByTitle("Video: Intro to Java")).toBeInTheDocument();
  });

  test("an old link redirects to the new slug; a missing item says so", async () => {
    learningServices.detail.mockResolvedValueOnce({ redirectTo: "new-slug" }).mockResolvedValueOnce({ card: card({ slug: "new-slug" }), bodyHtml: "<p>x</p>", relatedQuizzes: [] });
    renderAt(<Routes><Route path="/learn/:kind/:slug" element={<><LearnDetailPage /><Where /></>} /></Routes>, "/learn/tutorial/old-slug");
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/learn/tutorial/new-slug"));
    await waitFor(() => expect(learningServices.detail).toHaveBeenLastCalledWith("tutorial", "new-slug"));
  });

  test("not visible content is a 404 page", async () => {
    learningServices.detail.mockRejectedValue(apiError(404, "NOT_FOUND"));
    renderAt(<Routes><Route path="/learn/:kind/:slug" element={<LearnDetailPage />} /></Routes>, "/learn/note/secret");
    expect(await screen.findByText("We could not find that")).toBeInTheDocument();
  });

  test("note: download saves the PDF; logged out + login required shows a login prompt", async () => {
    const note = card({ id: 20, kind: "NOTE", slug: "sql-notes", title: "SQL notes", pageCount: 5, sizeBytes: 4096, downloadCount: 3 });
    learningServices.detail.mockResolvedValue({ card: note, bodyHtml: null, relatedQuizzes: [] });
    const blob = new Blob(["%PDF"]);
    learningServices.download.mockResolvedValueOnce(blob).mockRejectedValueOnce(apiError(401, "LOGIN_REQUIRED"));
    renderAt(<Routes><Route path="/learn/:kind/:slug" element={<LearnDetailPage />} /></Routes>, "/learn/note/sql-notes");
    fireEvent.click(await screen.findByRole("button", { name: "Download PDF" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalledWith(blob, "sql-notes.pdf"));
    expect(learningServices.download).toHaveBeenCalledWith(20);
    fireEvent.click(screen.getByRole("button", { name: "Download PDF" }));
    expect(await screen.findByText("Log in to download this note.")).toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Log in" }).some((a) => (a.getAttribute("href") || "").startsWith("/login?returnTo="))).toBe(true);
  });

  test("member feed shows the audience of each item and uses the feed API", async () => {
    asStaff("STUDENT");
    learningServices.feed.mockResolvedValue({ items: [card({ visibility: "DEPARTMENT", title: "Dept notes" }), card({ id: 30, title: "Open item" })], nextCursor: null });
    renderAt(<MemberLearningPage />, "/learning");
    expect(await screen.findByText("Dept notes")).toBeInTheDocument();
    expect(screen.getByText("Departments")).toBeInTheDocument();
    expect(learningServices.feed).toHaveBeenCalledWith(expect.objectContaining({ sort: "latest" }));
  });

  test("home page shows learning rows and keeps the existing content", async () => {
    learningServices.home.mockResolvedValue({ categories: [], latestTutorials: [card()], latestBlogs: [], popularNotes: [] });
    renderAt(<HomePage />, "/");
    expect(await screen.findByText("Latest tutorials")).toBeInTheDocument();
    expect(screen.queryByText("Latest blogs")).not.toBeInTheDocument();
    expect(screen.getAllByRole("link", { name: "Register your college" }).length).toBeGreaterThan(0);
  });

  test("home learning rows can be hidden from site content", async () => {
    learningServices.home.mockResolvedValue({ categories: [], latestTutorials: [card()], latestBlogs: [], popularNotes: [] });
    axios.get.mockResolvedValue({ data: { page: "home", sections: { learning: { visible: false }, cta: { visible: true, headline: "Edited call to action", text: "t", buttonLabel: "Go", buttonLink: "/register" } } } });
    renderAt(<HomePage />, "/");
    await screen.findByText("Edited call to action");
    expect(screen.queryByText("Latest tutorials")).not.toBeInTheDocument();
  });
});
