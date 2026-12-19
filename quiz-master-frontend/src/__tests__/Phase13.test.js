import React from "react";
import { act, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { Route, Routes, useLocation } from "react-router-dom";
import { toast } from "react-toastify";
import DashboardPage from "../pages/analytics/DashboardPage";
import { ReportCatalogPage, ReportPage } from "../pages/reports/ReportsPage";
import MyExportsPage from "../pages/reports/MyExportsPage";
import AdminPlatformSettingsPage from "../pages/admin/AdminPlatformSettingsPage";
import AdminUsersPage from "../pages/admin/AdminUsersPage";
import { AdminDepartmentsPage, AdminTeachersPage, AdminStudentsPage } from "../pages/admin/AdminDirectoryPages";
import ProfilePage from "../pages/ProfilePage";
import StudioEditorPage from "../pages/learning/StudioEditorPage";
import HomePage from "../pages/public/HomePage";
import LearningCard from "../components/learning/LearningCard";
import SecureImage from "../components/ui/SecureImage";
import { navFor } from "../components/ui/AppShell";
import analyticsServices from "../services/analyticsServices";
import adminServices from "../services/adminServices";
import accountServices from "../services/accountServices";
import learningServices from "../services/learningServices";
import quizManageServices from "../services/quizManageServices";
import orgServices from "../services/orgServices";
import axios from "axios";
import { clearSiteContentCache } from "../content/useSiteContent";
import { saveBlob } from "../lib/download";
import { apiMessage, formatCell, formatMetric, offsetsToText, textToOffsets } from "../lib/reportRules";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("axios");
jest.mock("../services/analyticsServices");
jest.mock("../services/adminServices");
jest.mock("../services/accountServices");
jest.mock("../services/learningServices");
jest.mock("../services/quizManageServices");
jest.mock("../services/orgServices");
jest.mock("../services/resultServices");
jest.mock("../lib/download");
// Charts need a real layout engine; the numbers they draw are checked through the text alternative.
jest.mock("recharts", () => {
  const Pass = ({ children }) => <div data-testid="chart">{children}</div>;
  const Nothing = () => null;
  return { ResponsiveContainer: Pass, LineChart: Pass, CartesianGrid: Nothing, Line: Nothing, XAxis: Nothing, YAxis: Nothing, Tooltip: Nothing };
});

const apiError = (status, code, message = "x", fields = {}) => Object.assign(new Error(message), { api: { status, code, message, fields, data: {} } });
const Where = () => <p data-testid="where">{useLocation().pathname}</p>;

const dashboard = (o = {}) => ({
  type: "platform", title: "Platform dashboard", days: 30, from: "2026-11-21", to: "2026-12-20", updatedAt: "2026-12-20T08:30:00Z", updatedAtIst: "2026-12-20 14:00", cached: false,
  metrics: [
    { key: "attempts", label: "Attempts", value: 1234, unit: "COUNT", hint: "Exam attempts in the period." },
    { key: "pass", label: "Pass rate", value: 71.5, unit: "PERCENT", hint: null },
    { key: "sales", label: "Paid sales", value: 2500.5, unit: "INR", hint: null },
  ],
  series: [{ key: "attemptsPerDay", label: "Attempts per day", unit: "COUNT", points: [{ date: "2026-12-19", value: 3 }, { date: "2026-12-20", value: 5 }] }],
  tables: [{ key: "topQuizzes", title: "Top quizzes", columns: [{ key: "title", label: "Quiz", type: "TEXT" }, { key: "attempts", label: "Attempts", type: "INT" }], rows: [["Java basics", 40]] }],
  ...o,
});

const entry = (o = {}) => ({
  key: "results", title: "Results", description: "Every attempt with its score.",
  filters: ["from", "to", "status", "quizId"], statuses: ["EVALUATED", "SUBMITTED"],
  columns: [{ key: "student", label: "Student", type: "TEXT" }, { key: "score", label: "Score", type: "PERCENT" }, { key: "on", label: "Date", type: "DATE" }],
  ...o,
});
const page = (o = {}) => ({ key: "results", title: "Results", columns: entry().columns, rows: [["Asha Rao", 82.5, "2026-12-18"]], nextCursor: null, filters: "", ...o });

beforeEach(() => {
  localStorage.clear();
  clearSiteContentCache();
  jest.resetAllMocks();
  quizManageServices.categoryTree.mockResolvedValue([]);
  quizManageServices.listQuizzes.mockResolvedValue({ items: [], nextCursor: null });
  orgServices.listDepartments.mockResolvedValue({ items: [], nextCursor: null });
  learningServices.home.mockResolvedValue({ categories: [], latestTutorials: [], latestBlogs: [], popularNotes: [], rowsVisible: true });
  axios.get.mockRejectedValue(new Error("down"));
});

const asAdmin = () => setSession({ roles: ["ADMIN", "USER"] });
const asStaff = (role) => setSession({ roles: ["USER"], memberships: [membership(1, "Alpha", role)], activeOrganisationId: 1 });

describe("rules", () => {
  test("report cells use YYYY-MM-DD dates, rupees and one-decimal percentages", () => {
    expect(formatCell("2026-12-18", "DATE")).toBe("2026-12-18");
    expect(formatCell("2026-12-18T10:00:00Z", "DATE")).toMatch(/^\d{4}-\d{2}-\d{2}$/);
    expect(formatCell(1500, "MONEY")).toBe("\u20B91,500.00");
    expect(formatCell(82.456, "PERCENT")).toBe("82.5%");
    expect(formatCell(null, "TEXT")).toBe("-");
    expect(formatMetric(12, "COUNT")).toBe("12");
    expect(formatMetric(12.5, "INR")).toBe("\u20B912.50");
  });
  test("reminder offsets convert between hours and ISO durations", () => {
    expect(offsetsToText(["PT24H", "PT30M"])).toBe("24h, 30m");
    expect(textToOffsets("24, 1h, 30m")).toEqual(["PT24H", "PT1H", "PT30M"]);
    expect(textToOffsets("soon")).toBeNull();
    expect(textToOffsets("")).toEqual([]);
  });
  test("known error codes get plain messages", () => {
    expect(apiMessage(apiError(403, "FILTER_NOT_ALLOWED"))).toMatch(/filters is not available/);
    expect(apiMessage(apiError(409, "LAST_ADMIN"))).toMatch(/last active administrator/);
    expect(apiMessage(apiError(500, "OTHER", "Server says no"))).toBe("Server says no");
  });
  test("every role has charts, reports and exports in its menu; admin has the new admin screens", () => {
    ["PLATFORM_ADMIN", "COLLEGE_ADMIN", "TEACHER", "STUDENT", "CREATOR", "PARTICIPANT"].forEach((r) => {
      expect(navFor(r).map((n) => n.to)).toEqual(expect.arrayContaining(["/analytics", "/reports", "/exports"]));
    });
    expect(navFor("PLATFORM_ADMIN").map((n) => n.to)).toEqual(expect.arrayContaining(["/admin/platform-settings", "/admin/departments", "/admin/teachers", "/admin/students"]));
    expect(navFor("TEACHER").map((n) => n.to)).not.toContain("/admin/platform-settings");
    expect(navFor("COLLEGE_ADMIN").map((n) => n.to)).not.toContain("/admin/teachers");
  });
});

describe("dashboards", () => {
  const renderDash = (path) => renderAt(<Routes><Route path="/analytics" element={<DashboardPage />} /><Route path="/analytics/:type" element={<DashboardPage />} /></Routes>, path);

  test("a platform admin lands on the platform dashboard: number cards, chart text, table, updated time", async () => {
    asAdmin();
    analyticsServices.listDashboards.mockResolvedValue([{ type: "platform", title: "Platform" }, { type: "student", title: "My results" }]);
    analyticsServices.getDashboard.mockResolvedValue(dashboard());
    renderDash("/analytics");
    expect(await screen.findByText("1,234")).toBeInTheDocument();
    expect(screen.getByText("71.5%")).toBeInTheDocument();
    expect(screen.getByText("\u20B92,500.50")).toBeInTheDocument();
    expect(screen.getByRole("img", { name: /Attempts per day: 2 days, total 8/ })).toBeInTheDocument();
    expect(screen.getByText("Java basics")).toBeInTheDocument();
    expect(screen.getByText(/Updated 2026-12-20 14:00 IST/)).toBeInTheDocument();
    expect(screen.getByRole("tab", { name: "My results" })).toBeInTheDocument();
    expect(analyticsServices.getDashboard).toHaveBeenCalledWith("platform", { days: 30, refresh: false });
  });

  test("the period selector reloads, Refresh bypasses the cache and a cached note is shown", async () => {
    asAdmin();
    analyticsServices.listDashboards.mockResolvedValue([{ type: "platform", title: "Platform" }]);
    analyticsServices.getDashboard.mockResolvedValue(dashboard({ cached: true }));
    renderDash("/analytics/platform");
    expect(await screen.findByText(/kept for a few minutes/)).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Period"), { target: { value: "90" } });
    await waitFor(() => expect(analyticsServices.getDashboard).toHaveBeenLastCalledWith("platform", { days: 90, refresh: false }));
    fireEvent.click(screen.getByRole("button", { name: "Refresh" }));
    await waitFor(() => expect(analyticsServices.getDashboard).toHaveBeenLastCalledWith("platform", { days: 90, refresh: true }));
  });

  test("refreshing too often shows the rate-limit message", async () => {
    asAdmin();
    const err = jest.spyOn(toast, "error").mockImplementation(() => {});
    analyticsServices.listDashboards.mockResolvedValue([{ type: "platform", title: "Platform" }]);
    analyticsServices.getDashboard.mockResolvedValueOnce(dashboard()).mockRejectedValueOnce(apiError(429, "RATE_LIMITED", "Too many"));
    renderDash("/analytics/platform");
    await screen.findByText("1,234");
    fireEvent.click(screen.getByRole("button", { name: "Refresh" }));
    await waitFor(() => expect(err).toHaveBeenCalledWith(expect.stringMatching(/refreshing too quickly/), expect.anything()));
    expect(screen.getByText("1,234")).toBeInTheDocument();
  });

  test("a student only gets their own dashboard; another role's address is refused", async () => {
    asStaff("STUDENT");
    analyticsServices.listDashboards.mockResolvedValue([{ type: "student", title: "My results" }]);
    renderDash("/analytics/platform");
    expect(await screen.findByText("Your role cannot open this dashboard.")).toBeInTheDocument();
    expect(analyticsServices.getDashboard).not.toHaveBeenCalled();
    expect(screen.queryByRole("tab")).not.toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Go to my dashboard" })).toHaveAttribute("href", "/analytics/student");
  });

  test("a teacher sees the teacher dashboard first and can switch to My results", async () => {
    asStaff("TEACHER");
    analyticsServices.listDashboards.mockResolvedValue([{ type: "teacher", title: "Teacher" }, { type: "student", title: "My results" }]);
    analyticsServices.getDashboard.mockImplementation(async (t) => dashboard({ type: t, title: t === "teacher" ? "Teacher dashboard" : "My results dashboard" }));
    renderDash("/analytics");
    expect(await screen.findByRole("heading", { name: "Teacher dashboard" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("tab", { name: "My results" }));
    expect(await screen.findByRole("heading", { name: "My results dashboard" })).toBeInTheDocument();
  });

  test("a refused dashboard shows the plain message", async () => {
    asStaff("COLLEGE_ADMIN");
    analyticsServices.listDashboards.mockResolvedValue([{ type: "college", title: "College" }]);
    analyticsServices.getDashboard.mockRejectedValue(apiError(403, "DASHBOARD_NOT_ALLOWED", "no"));
    renderDash("/analytics/college");
    expect(await screen.findByText("Your role cannot open this dashboard.")).toBeInTheDocument();
  });
});

describe("reports", () => {
  const renderReport = (path = "/reports/results") => renderAt(<><Routes><Route path="/reports" element={<ReportCatalogPage />} /><Route path="/reports/:key" element={<ReportPage />} /></Routes><Where /></>, path);

  test("the catalog lists the reports of the role and opens one", async () => {
    asStaff("TEACHER");
    analyticsServices.listReports.mockResolvedValue([entry(), entry({ key: "results-by-quiz", title: "Results by quiz", description: "Average per quiz." })]);
    renderReport("/reports");
    expect(await screen.findByText("Results by quiz")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Results" })).toHaveAttribute("href", "/reports/results");
    expect(screen.getByRole("button", { name: "Grid" })).toBeInTheDocument();
  });

  test("a report shows only the filters of its catalog entry and sends them as the query", async () => {
    asStaff("TEACHER");
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.getReport.mockResolvedValue(page());
    renderReport();
    expect(await screen.findByText("Asha Rao")).toBeInTheDocument();
    expect(screen.getByText("82.5%")).toBeInTheDocument();
    expect(screen.getByText("2026-12-18")).toBeInTheDocument();
    expect(screen.getByLabelText("From date")).toBeInTheDocument();
    expect(screen.queryByLabelText("Payment gateway")).not.toBeInTheDocument();
    expect(screen.queryByLabelText("College ID")).not.toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-12-01" } });
    fireEvent.change(screen.getByLabelText("To date"), { target: { value: "2026-12-19" } });
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "EVALUATED" } });
    fireEvent.change(screen.getByLabelText("Quiz ID"), { target: { value: "7" } });
    await waitFor(() => expect(analyticsServices.getReport).toHaveBeenLastCalledWith("results", expect.objectContaining({ from: "2026-12-01", to: "2026-12-19", status: "EVALUATED", quizId: "7", limit: 50 })));
    expect(analyticsServices.getReport.mock.calls[0][1].cursor).toBeNull();
  });

  test("an end date before the start date is refused on screen and never sent", async () => {
    asStaff("TEACHER");
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.getReport.mockResolvedValue(page());
    renderReport();
    await screen.findByText("Asha Rao");
    fireEvent.change(screen.getByLabelText("From date"), { target: { value: "2026-12-10" } });
    fireEvent.change(screen.getByLabelText("To date"), { target: { value: "2026-12-01" } });
    expect(await screen.findByText("The end date must not be before the start date.")).toBeInTheDocument();
    await act(async () => { await new Promise((r) => setTimeout(r, 450)); });
    expect(analyticsServices.getReport.mock.calls.some(([, p]) => p.from === "2026-12-10" && p.to === "2026-12-01")).toBe(false);
  });

  test("results load page by page with the cursor", async () => {
    asStaff("COLLEGE_ADMIN");
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.getReport.mockResolvedValueOnce(page({ nextCursor: 55 })).mockResolvedValueOnce(page({ rows: [["Ravi K", 40, "2026-12-17"]], nextCursor: null }));
    renderReport();
    fireEvent.click(await screen.findByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Ravi K")).toBeInTheDocument();
    expect(screen.getByText("Asha Rao")).toBeInTheDocument();
    expect(analyticsServices.getReport).toHaveBeenLastCalledWith("results", expect.objectContaining({ cursor: 55 }));
  });

  test("a small export downloads the file at once, with the filters on screen", async () => {
    asStaff("TEACHER");
    const ok = jest.spyOn(toast, "success").mockImplementation(() => {});
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.getReport.mockResolvedValue(page());
    const blob = new Blob(["x"]);
    analyticsServices.exportReport.mockResolvedValue({ status: 200, blob, fileName: "results-2026-12-20.xlsx" });
    renderReport();
    await screen.findByText("Asha Rao");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "EVALUATED" } });
    fireEvent.click(screen.getByRole("button", { name: "Export report" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Export as Excel" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalledWith(blob, "results-2026-12-20.xlsx"));
    expect(analyticsServices.exportReport).toHaveBeenCalledWith("results", "xlsx", { status: "EVALUATED" });
    expect(ok).toHaveBeenCalled();
    expect(screen.queryByRole("link", { name: "Open My exports" })).not.toBeInTheDocument();
  });

  test("a large export (202) is queued: a toast and a link to My exports, nothing is downloaded", async () => {
    asStaff("TEACHER");
    const info = jest.spyOn(toast, "info").mockImplementation(() => {});
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.getReport.mockResolvedValue(page());
    analyticsServices.exportReport.mockResolvedValue({ status: 202, json: { id: 4, status: "QUEUED" } });
    renderReport();
    await screen.findByText("Asha Rao");
    fireEvent.click(screen.getByRole("button", { name: "Export report" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Export as PDF" }));
    expect(await screen.findByRole("status")).toHaveTextContent(/being prepared in the background/);
    expect(screen.getByRole("link", { name: "Open My exports" })).toHaveAttribute("href", "/exports");
    expect(info).toHaveBeenCalled();
    expect(saveBlob).not.toHaveBeenCalled();
  });

  test("a refused filter on export shows the plain message", async () => {
    asStaff("TEACHER");
    jest.spyOn(toast, "error").mockImplementation(() => {});
    analyticsServices.listReports.mockResolvedValue([entry()]);
    analyticsServices.getReport.mockResolvedValue(page());
    analyticsServices.exportReport.mockRejectedValue(apiError(403, "FILTER_NOT_ALLOWED", "x"));
    renderReport();
    await screen.findByText("Asha Rao");
    fireEvent.click(screen.getByRole("button", { name: "Export report" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Export as CSV" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/One of the filters is not available for your role/);
  });

  test("a report the role cannot run is refused", async () => {
    asStaff("STUDENT");
    analyticsServices.listReports.mockResolvedValue([entry()]);
    renderReport("/reports/users");
    expect(await screen.findByText("Your role cannot open this report")).toBeInTheDocument();
    expect(analyticsServices.getReport).not.toHaveBeenCalled();
  });

  test("a platform admin sees the college and payment gateway filters of a payments report", async () => {
    asAdmin();
    analyticsServices.listReports.mockResolvedValue([entry({ key: "payments", title: "Payments", filters: ["from", "to", "organisationId", "gateway"], statuses: [] })]);
    analyticsServices.getReport.mockResolvedValue(page({ key: "payments" }));
    renderReport("/reports/payments");
    expect(await screen.findByLabelText("College ID")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Payment gateway"), { target: { value: "STRIPE" } });
    await waitFor(() => expect(analyticsServices.getReport).toHaveBeenLastCalledWith("payments", expect.objectContaining({ gateway: "STRIPE" })));
  });
});

describe("my exports", () => {
  const job = (o = {}) => ({ id: 1, reportKey: "results", reportTitle: "Results", format: "XLSX", status: "DONE", rowCount: 12000, sizeBytes: 2097152, createdAt: "2026-12-20T08:00:00Z", finishedAt: "2026-12-20T08:01:00Z", expiresAt: "2026-12-27T08:01:00Z", error: null, downloadUrl: "/api/exports/1/download", ...o });

  test("lists status, size and expiry date; only a ready export can be downloaded", async () => {
    asStaff("TEACHER");
    analyticsServices.listExports.mockResolvedValue({ items: [job(), job({ id: 2, status: "QUEUED", reportTitle: "Payments", expiresAt: null, sizeBytes: null, rowCount: null })], nextCursor: null });
    renderAt(<MyExportsPage />, "/exports");
    expect(await screen.findByText("Ready")).toBeInTheDocument();
    expect(screen.getByText("Queued")).toBeInTheDocument();
    expect(screen.getByText("2026-12-27")).toBeInTheDocument();
    expect(screen.getByText("2.0 MB")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Payments export" }));
    expect(screen.getByRole("menuitem", { name: "Download Payments" })).toBeDisabled();
  });

  test("download goes through the token client and saves the file", async () => {
    asStaff("TEACHER");
    const blob = new Blob(["x"]);
    analyticsServices.listExports.mockResolvedValue({ items: [job()], nextCursor: null });
    analyticsServices.downloadExport.mockResolvedValue(blob);
    renderAt(<MyExportsPage />, "/exports");
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Results export" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Download Results" }));
    await waitFor(() => expect(saveBlob).toHaveBeenCalledWith(blob, "results-2026-12-20.xlsx"));
    expect(analyticsServices.downloadExport).toHaveBeenCalledWith(1);
  });

  test("an expired export says so in plain words", async () => {
    asStaff("TEACHER");
    const err = jest.spyOn(toast, "error").mockImplementation(() => {});
    analyticsServices.listExports.mockResolvedValue({ items: [job()], nextCursor: null });
    analyticsServices.downloadExport.mockRejectedValue(apiError(410, "EXPORT_EXPIRED"));
    renderAt(<MyExportsPage />, "/exports");
    fireEvent.click(await screen.findByRole("button", { name: "Actions for Results export" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Download Results" }));
    await waitFor(() => expect(err).toHaveBeenCalledWith(expect.stringMatching(/has expired/), expect.anything()));
  });

  test("a failed export shows its failure instead of a download", async () => {
    asStaff("TEACHER");
    analyticsServices.listExports.mockResolvedValue({ items: [job({ status: "FAILED", error: "boom" })], nextCursor: null });
    renderAt(<MyExportsPage />, "/exports");
    expect(await screen.findByText(/Request it again from the report/)).toBeInTheDocument();
    expect(screen.getByText("Failed")).toBeInTheDocument();
  });

  test("more exports load with the cursor", async () => {
    asStaff("TEACHER");
    analyticsServices.listExports.mockResolvedValueOnce({ items: [job()], nextCursor: 9 }).mockResolvedValueOnce({ items: [job({ id: 8, reportTitle: "Older report" })], nextCursor: null });
    renderAt(<MyExportsPage />, "/exports");
    fireEvent.click(await screen.findByRole("button", { name: "Load more" }));
    expect(await screen.findByText("Older report")).toBeInTheDocument();
    expect(analyticsServices.listExports).toHaveBeenLastCalledWith(expect.objectContaining({ cursor: 9 }));
  });
});

describe("platform settings", () => {
  const settings = (o = {}) => ({
    senderName: "Quiz Master", senderAddress: "no-reply@example.com", commissionDefaultPercent: 10, requireVerifiedEmailToAttempt: false, examReminderOffsets: ["PT24H", "PT1H"],
    contactFormEnabled: true, requireReviewForPublic: true, requireLoginForNoteDownload: false, learningNoteMaxMb: 20, collegeMediaQuotaMb: 500, homeLearningRowsVisible: true, ...o,
  });

  test("loads every setting, saves the whole form including the home rows switch", async () => {
    asAdmin();
    const ok = jest.spyOn(toast, "success").mockImplementation(() => {});
    adminServices.getPlatformSettings.mockResolvedValue(settings());
    adminServices.savePlatformSettings.mockImplementation(async (b) => b);
    renderAt(<AdminPlatformSettingsPage />, "/admin/platform-settings");
    expect(await screen.findByLabelText("Exam reminders (hours before the exam)")).toHaveValue("24h, 1h");
    expect(screen.getByLabelText("Platform commission on paid quizzes (%)")).toHaveValue(10);
    fireEvent.click(screen.getByLabelText(/Show learning rows on the home page/));
    fireEvent.change(screen.getByLabelText("Platform commission on paid quizzes (%)"), { target: { value: "12.5" } });
    fireEvent.change(screen.getByLabelText("Exam reminders (hours before the exam)"), { target: { value: "48, 2" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    await waitFor(() => expect(adminServices.savePlatformSettings).toHaveBeenCalled());
    const sent = adminServices.savePlatformSettings.mock.calls[0][0];
    expect(sent).toEqual(expect.objectContaining({ homeLearningRowsVisible: false, commissionDefaultPercent: "12.5", examReminderOffsets: ["PT48H", "PT2H"], learningNoteMaxMb: 20, contactFormEnabled: true }));
    expect(sent.examReminderText).toBeUndefined();
    await waitFor(() => expect(ok).toHaveBeenCalled());
  });

  test("wrong values are explained and nothing is saved", async () => {
    asAdmin();
    adminServices.getPlatformSettings.mockResolvedValue(settings());
    renderAt(<AdminPlatformSettingsPage />, "/admin/platform-settings");
    fireEvent.change(await screen.findByLabelText("Platform commission on paid quizzes (%)"), { target: { value: "150" } });
    fireEvent.change(screen.getByLabelText("Exam reminders (hours before the exam)"), { target: { value: "soon" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    expect(await screen.findByText("Enter a percentage from 0 to 100.")).toBeInTheDocument();
    expect(screen.getByText(/Use hours separated by commas/)).toBeInTheDocument();
    expect(adminServices.savePlatformSettings).not.toHaveBeenCalled();
  });

  test("a server refusal is shown", async () => {
    asAdmin();
    adminServices.getPlatformSettings.mockResolvedValue(settings());
    adminServices.savePlatformSettings.mockRejectedValue(apiError(400, "VALIDATION", "Sender address is not valid", { senderAddress: "Not an address" }));
    renderAt(<AdminPlatformSettingsPage />, "/admin/platform-settings");
    await screen.findByLabelText("Sender name");
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    expect(await screen.findByText("Sender address is not valid")).toBeInTheDocument();
    expect(screen.getByText("Not an address")).toBeInTheDocument();
  });
});

describe("platform role editor", () => {
  const user = (o = {}) => ({ userId: 2, username: "ravi", email: "ravi@example.com", firstName: "Ravi", lastName: "K", active: true, createdAt: "2026-11-01T10:00:00Z", roles: ["USER"], ...o });
  const open = async (u) => {
    adminServices.listUsers.mockResolvedValue({ items: [u], nextCursor: null });
    renderAt(<AdminUsersPage />, "/admin/users");
    fireEvent.click(await screen.findByRole("button", { name: "Actions for ravi" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Change platform role of ravi" }));
    return screen.findByRole("dialog");
  };

  test("a reason is required, then the role is sent and the row updates", async () => {
    asAdmin();
    jest.spyOn(toast, "success").mockImplementation(() => {});
    adminServices.changePlatformRoles.mockResolvedValue(user({ roles: ["ADMIN", "USER"] }));
    const dlg = await open(user());
    expect(within(dlg).getByRole("button", { name: "No change" })).toBeDisabled();
    fireEvent.click(within(dlg).getByLabelText(/Platform administrator/));
    fireEvent.click(within(dlg).getByRole("button", { name: "Make administrator" }));
    expect(await within(dlg).findByText(/Say why the role is changed/)).toBeInTheDocument();
    expect(adminServices.changePlatformRoles).not.toHaveBeenCalled();
    fireEvent.change(within(dlg).getByLabelText(/Reason/), { target: { value: "New head of platform" } });
    fireEvent.click(within(dlg).getByRole("button", { name: "Make administrator" }));
    await waitFor(() => expect(adminServices.changePlatformRoles).toHaveBeenCalledWith(2, ["ADMIN", "USER"], "New head of platform"));
    await waitFor(() => expect(screen.queryByRole("dialog")).not.toBeInTheDocument());
    expect(screen.getByText("ADMIN, USER")).toBeInTheDocument();
  });

  test("removing the last administrator is refused with a clear message", async () => {
    asAdmin();
    adminServices.changePlatformRoles.mockRejectedValue(apiError(409, "LAST_ADMIN", "server text"));
    const dlg = await open(user({ roles: ["ADMIN", "USER"] }));
    fireEvent.click(within(dlg).getByLabelText(/Platform administrator/));
    fireEvent.change(within(dlg).getByLabelText(/Reason/), { target: { value: "Left the company" } });
    fireEvent.click(within(dlg).getByRole("button", { name: "Remove administrator" }));
    expect(await within(dlg).findByRole("alert")).toHaveTextContent("This is the last active administrator. Make someone else an administrator first.");
    expect(screen.getByRole("dialog")).toBeInTheDocument();
  });

  test("removing your own administrator role is refused with a clear message", async () => {
    asAdmin();
    adminServices.changePlatformRoles.mockRejectedValue(apiError(409, "CANNOT_REMOVE_OWN_ADMIN", "server text"));
    const dlg = await open(user({ roles: ["ADMIN", "USER"] }));
    fireEvent.click(within(dlg).getByLabelText(/Platform administrator/));
    fireEvent.change(within(dlg).getByLabelText(/Reason/), { target: { value: "Testing" } });
    fireEvent.click(within(dlg).getByRole("button", { name: "Remove administrator" }));
    expect(await within(dlg).findByRole("alert")).toHaveTextContent(/cannot remove your own administrator role/);
  });

  test("your own row has no role or suspend actions", async () => {
    asAdmin();
    adminServices.listUsers.mockResolvedValue({ items: [user({ userId: 1, username: "asha" })], nextCursor: null });
    renderAt(<AdminUsersPage />, "/admin/users");
    expect(await screen.findByText("You")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /Actions for asha/ })).not.toBeInTheDocument();
  });
});

describe("admin departments, teachers and students", () => {
  test("departments list with college link, counts and Grid / Table toggle", async () => {
    asAdmin();
    adminServices.listDepartments.mockResolvedValue({ items: [{ id: 3, name: "Physics", status: "ACTIVE", organisationId: 9, organisationName: "Alpha College", teachers: 4, students: 120, createdAt: "2026-11-01T10:00:00Z" }], nextCursor: 3 });
    renderAt(<AdminDepartmentsPage />, "/admin/departments");
    expect(await screen.findByText("Physics")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Alpha College" })).toHaveAttribute("href", "/admin/colleges/9");
    expect(screen.getByText("120")).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Grid" })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: "Load more" })).toBeInTheDocument();
  });

  test("teachers: search and status go to the list call; students show the registration number", async () => {
    asAdmin();
    adminServices.listTeachers.mockResolvedValue({ items: [{ membershipId: 1, userId: 5, name: "Mira S", username: "mira", email: "m@x.com", role: "TEACHER", status: "ACTIVE", organisationId: 9, organisationName: "Alpha College", departments: [{ id: 3, name: "Physics" }], createdAt: "2026-11-02T10:00:00Z" }], nextCursor: null });
    const { unmount } = renderAt(<AdminTeachersPage />, "/admin/teachers");
    expect(await screen.findByText("Mira S")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "SUSPENDED" } });
    fireEvent.change(screen.getByLabelText(/Search name/), { target: { value: "mir" } });
    await waitFor(() => expect(adminServices.listTeachers).toHaveBeenLastCalledWith(expect.objectContaining({ q: "mir", status: "SUSPENDED" })));
    unmount();
    adminServices.listStudents.mockResolvedValue({ items: [{ membershipId: 2, userId: 6, name: "Tara P", username: "tara", email: "t@x.com", role: "STUDENT", status: "ACTIVE", registrationNo: "REG-77", organisationId: 9, organisationName: "Alpha College", departments: [], createdAt: "2026-11-03T10:00:00Z" }], nextCursor: null });
    renderAt(<AdminStudentsPage />, "/admin/students");
    expect(await screen.findByText("REG-77")).toBeInTheDocument();
    expect(screen.getByText("2026-11-03")).toBeInTheDocument();
  });
});

describe("change email", () => {
  const me = (o = {}) => ({ user: { userId: 1, firstName: "Asha", lastName: "Rao", username: "asha", email: "asha@example.com", roles: [{ roleName: "USER" }] }, memberships: [], activeOrganisationId: null, mustChangePassword: false, emailVerified: true, pendingEmail: null, ...o });
  beforeEach(() => {
    accountServices.fetchMe.mockResolvedValue(me());
  });

  test("asks for the new address and the password, then shows the waiting-for-verification notice", async () => {
    asStaff("STUDENT");
    jest.spyOn(toast, "success").mockImplementation(() => {});
    accountServices.changeEmail.mockResolvedValue({ status: "PENDING", pendingEmail: "new@example.com" });
    renderAt(<ProfilePage />, "/profile");
    const form = await screen.findByRole("form", { name: "Change email address" });
    fireEvent.click(within(form).getByRole("button", { name: "Send verification link" }));
    expect(await within(form).findByText("Enter your new email address.")).toBeInTheDocument();
    expect(within(form).getByText(/Enter your current password/)).toBeInTheDocument();
    fireEvent.change(within(form).getByLabelText("New email address"), { target: { value: "asha@example.com" } });
    fireEvent.change(within(form).getByLabelText("Current password"), { target: { value: "secret-pw" } });
    fireEvent.click(within(form).getByRole("button", { name: "Send verification link" }));
    expect(await within(form).findByText("This is already your email address.")).toBeInTheDocument();
    fireEvent.change(within(form).getByLabelText("New email address"), { target: { value: "new@example.com" } });
    fireEvent.click(within(form).getByRole("button", { name: "Send verification link" }));
    await waitFor(() => expect(accountServices.changeEmail).toHaveBeenCalledWith("new@example.com", "secret-pw"));
    expect(await screen.findByText("new@example.com", { selector: "strong" })).toBeInTheDocument();
    expect(screen.getByText(/Until you do, you keep signing in with asha@example.com/)).toBeInTheDocument();
    expect(within(form).getByLabelText("Current password")).toHaveValue("");
  });

  test("a pending change from the server is shown on load, and a wrong password is explained", async () => {
    asStaff("STUDENT");
    accountServices.fetchMe.mockResolvedValue(me({ pendingEmail: "waiting@example.com" }));
    accountServices.changeEmail.mockRejectedValue(apiError(400, "VALIDATION", "Password is wrong", { currentPassword: "That password is not right." }));
    renderAt(<ProfilePage />, "/profile");
    expect(await screen.findByText("waiting@example.com", { selector: "strong" })).toBeInTheDocument();
    const form = screen.getByRole("form", { name: "Change email address" });
    fireEvent.change(within(form).getByLabelText("New email address"), { target: { value: "other@example.com" } });
    fireEvent.change(within(form).getByLabelText("Current password"), { target: { value: "bad" } });
    fireEvent.click(within(form).getByRole("button", { name: "Send verification link" }));
    expect(await within(form).findByText("That password is not right.")).toBeInTheDocument();
  });

  test("an address that is already taken shows the server's message", async () => {
    asStaff("STUDENT");
    accountServices.changeEmail.mockRejectedValue(apiError(409, "EMAIL_TAKEN", "That email address is already in use."));
    renderAt(<ProfilePage />, "/profile");
    const form = await screen.findByRole("form", { name: "Change email address" });
    fireEvent.change(within(form).getByLabelText("New email address"), { target: { value: "taken@example.com" } });
    fireEvent.change(within(form).getByLabelText("Current password"), { target: { value: "pw" } });
    fireEvent.click(within(form).getByRole("button", { name: "Send verification link" }));
    expect(await within(form).findByText("That email address is already in use.")).toBeInTheDocument();
  });
});

describe("learning covers and home rows", () => {
  const item = (o = {}) => ({
    id: 5, kind: "TUTORIAL", ownerType: "COLLEGE", ownerName: "Alpha", authorName: "Asha", title: "Intro", slug: "intro", summary: "s", bodyHtml: "<p>Hi</p>", videoUrl: null, categoryId: null, categoryTitle: null,
    tags: [], coverUrl: "/api/public/media/9", visibility: "COLLEGE", departments: [], relatedQuizzes: [], status: "DRAFT", viewCount: 0, downloadCount: 0, file: null, pendingRevision: null,
    allowedVisibility: ["COLLEGE", "DEPARTMENT"], allowedActions: ["EDIT", "PUBLISH", "ARCHIVE", "DELETE"], publicPath: "/learn/tutorial/intro", createdAt: "2026-12-18T10:00:00Z", updatedAt: "2026-12-19T10:00:00Z", ...o,
  });

  test("the editor can remove the cover after a confirmation", async () => {
    asStaff("COLLEGE_ADMIN");
    learningServices.get.mockResolvedValue(item());
    learningServices.removeCover.mockResolvedValue(item({ coverUrl: null }));
    renderAt(<Routes><Route path="/studio/learning/:id" element={<StudioEditorPage />} /></Routes>, "/studio/learning/5");
    fireEvent.click(await screen.findByRole("button", { name: "Remove cover" }));
    fireEvent.click(within(await screen.findByRole("dialog")).getByRole("button", { name: "Remove" }));
    await waitFor(() => expect(learningServices.removeCover).toHaveBeenCalledWith(5));
    expect(await screen.findByRole("button", { name: "Upload cover" })).toBeInTheDocument();
  });

  test("a private cover is fetched with the login token and shown from a temporary address that is released", async () => {
    const revoke = jest.fn();
    URL.createObjectURL = jest.fn(() => "blob:cover-1");
    URL.revokeObjectURL = revoke;
    learningServices.coverBlob.mockResolvedValue(new Blob(["img"]));
    const { unmount } = render(<SecureImage src="/api/learning/items/5/cover?v=3" alt="Cover" />);
    const img = await screen.findByAltText("Cover");
    expect(img).toHaveAttribute("src", "blob:cover-1");
    expect(learningServices.coverBlob).toHaveBeenCalledWith("/api/learning/items/5/cover?v=3");
    unmount();
    expect(revoke).toHaveBeenCalledWith("blob:cover-1");
  });

  test("a public cover keeps its address and is not fetched with a token", () => {
    render(<SecureImage src="/api/public/media/9" alt="Cover" />);
    expect(screen.getByAltText("Cover")).toHaveAttribute("src", "/api/public/media/9");
    expect(learningServices.coverBlob).not.toHaveBeenCalled();
  });

  test("a card of college-only content shows its private cover through the token fetch", async () => {
    URL.createObjectURL = jest.fn(() => "blob:cover-2");
    URL.revokeObjectURL = jest.fn();
    learningServices.coverBlob.mockResolvedValue(new Blob(["img"]));
    renderAt(<LearningCard item={{ id: 5, kind: "TUTORIAL", title: "College only", slug: "x", coverUrl: "/api/learning/items/5/cover?v=1", visibility: "COLLEGE", path: "/learn/tutorial/x", viewCount: 1 }} />);
    await waitFor(() => expect(document.querySelector('img[src="blob:cover-2"]')).not.toBeNull());
  });

  test("home learning rows are hidden when the admin switched them off, and shown otherwise", async () => {
    const card = { id: 11, kind: "TUTORIAL", slug: "a", title: "Intro to Java", summary: "x", coverUrl: null, visibility: "PUBLIC", path: "/learn/tutorial/a", viewCount: 1, publishedAt: "2026-12-18T10:00:00Z" };
    learningServices.home.mockResolvedValue({ categories: [], latestTutorials: [card], latestBlogs: [], popularNotes: [], rowsVisible: false });
    const first = renderAt(<HomePage />, "/");
    await screen.findAllByRole("link", { name: "Register your college" });
    await waitFor(() => expect(learningServices.home).toHaveBeenCalled());
    await act(async () => { await Promise.resolve(); });
    expect(screen.queryByText("Latest tutorials")).not.toBeInTheDocument();
    first.unmount();
    learningServices.home.mockResolvedValue({ categories: [], latestTutorials: [card], latestBlogs: [], popularNotes: [], rowsVisible: true });
    renderAt(<HomePage />, "/");
    expect(await screen.findByText("Latest tutorials")).toBeInTheDocument();
  });
});
