import React from "react";
import { Routes, Route } from "react-router-dom";
import { screen, fireEvent, waitFor, within } from "@testing-library/react";
import ImportWizardPage from "../pages/college/ImportWizardPage";
import ImportDetailPage from "../pages/college/ImportDetailPage";
import MembersView from "../components/org/MembersView";
import AdminEmailsPage from "../pages/admin/AdminEmailsPage";
import AdminDevMailboxPage from "../pages/admin/AdminDevMailboxPage";
import { navFor } from "../components/ui/AppShell";
import orgServices from "../services/orgServices";
import { fmtDateTime } from "../lib/format";
import adminServices from "../services/adminServices";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/orgServices");
jest.mock("../services/adminServices");

const view = (o = {}) => ({
  id: 5, status: "PREVIEWED", fileName: "people.csv", totalRows: 4, validRows: 2, existingUserRows: 1, errorRows: 1,
  createdCount: 0, addedCount: 0, skippedCount: 0, credentialsAvailable: false, credentialsState: "NONE", credentialsExpiresAt: null,
  createdByName: "Asha Rao", createdAt: "2026-12-18T09:30:00Z", expiresAt: "2026-12-19T09:30:00Z", committedAt: null, ...o,
});
const ROWS = [
  { id: 1, rowNo: 2, outcome: "VALID", result: null, role: "STUDENT", firstName: "Ria", lastName: "S", email: "ria@x.com", departments: "Physics", registrationNo: "R1", errors: {} },
  { id: 2, rowNo: 3, outcome: "ERROR", result: null, role: "STUDENT", firstName: "Bad", lastName: "", email: "bad", departments: "Nope", registrationNo: "", errors: { email: "Not a valid email" } },
];
const gone = (code) => Object.assign(new Error("gone"), { api: { status: 410, code, message: "gone", fields: {} } });

beforeAll(() => { global.URL.createObjectURL = jest.fn(() => "blob:x"); global.URL.revokeObjectURL = jest.fn(); });
beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  global.URL.createObjectURL = jest.fn(() => "blob:x");
  global.URL.revokeObjectURL = jest.fn();
  setSession({ memberships: [membership(1, "Alpha", "COLLEGE_ADMIN")], activeOrganisationId: 1 });
  orgServices.listImportRows.mockResolvedValue({ items: ROWS, nextCursor: null });
  orgServices.listDepartments.mockResolvedValue({ items: [], nextCursor: null });
});

const csvFile = (name = "people.csv", size) => {
  const f = new File(["a,b"], name, { type: "text/csv" });
  if (size) Object.defineProperty(f, "size", { value: size });
  return f;
};

test("wizard: upload, preview counts, import, credentials download once", async () => {
  orgServices.uploadImport.mockResolvedValue(view());
  orgServices.commitImport.mockResolvedValue(view({ status: "IMPORTED", createdCount: 2, addedCount: 1, skippedCount: 1, credentialsAvailable: true, credentialsState: "AVAILABLE", credentialsExpiresAt: "2026-12-19T09:30:00Z" }));
  orgServices.downloadImportCredentials.mockResolvedValue(new Blob(["x"]));
  renderAt(<ImportWizardPage />, "/college/imports/new");

  fireEvent.change(screen.getByLabelText(/CSV file/), { target: { files: [csvFile()] } });
  fireEvent.click(screen.getByRole("button", { name: "Upload and preview" }));

  expect(await screen.findByText("people.csv")).toBeInTheDocument();
  const summary = screen.getByLabelText("Import summary");
  expect(within(summary).getByText("New accounts").nextSibling).toHaveTextContent("2");
  expect(within(summary).getByText("Rows with errors").nextSibling).toHaveTextContent("1");
  expect(await screen.findByText("Not a valid email")).toBeInTheDocument();

  fireEvent.click(screen.getByRole("button", { name: /^Import 3 people/ }));
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Import" }));

  expect(await screen.findByText(/Download now - available once/)).toBeInTheDocument();
  expect(screen.getByText(new RegExp(`expires ${fmtDateTime("2026-12-19T09:30:00Z")}`))).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Download credentials (CSV)" }));
  const done = await screen.findByRole("button", { name: "Downloaded" });
  expect(done).toBeDisabled();
  expect(orgServices.downloadImportCredentials).toHaveBeenCalledTimes(1);
  expect(global.URL.createObjectURL).toHaveBeenCalled();
});

test("a 410 on the credentials shows a clear message and disables the button", async () => {
  orgServices.getImport.mockResolvedValue(view({ status: "IMPORTED", createdCount: 2, credentialsAvailable: true, credentialsState: "AVAILABLE", credentialsExpiresAt: "2026-12-19T09:30:00Z" }));
  orgServices.downloadImportCredentials.mockRejectedValue(gone("CREDENTIALS_ALREADY_DOWNLOADED"));
  renderAt(<Routes><Route path="/college/imports/:id" element={<ImportDetailPage />} /></Routes>, "/college/imports/5");
  fireEvent.click(await screen.findByRole("button", { name: "Download credentials (CSV)" }));
  expect(await screen.findByText(/already downloaded/)).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Downloaded" })).toBeDisabled();
});

test("upload errors from the server are shown on the file field", async () => {
  orgServices.uploadImport.mockRejectedValue({ api: { status: 400, message: "bad", fields: { file: "The file must be 1 MB or smaller" } } });
  renderAt(<ImportWizardPage />, "/college/imports/new");
  fireEvent.change(screen.getByLabelText(/CSV file/), { target: { files: [csvFile()] } });
  fireEvent.click(screen.getByRole("button", { name: "Upload and preview" }));
  expect(await screen.findByText("The file must be 1 MB or smaller")).toBeInTheDocument();
});

test("the client pre-check blocks a non-CSV file", async () => {
  renderAt(<ImportWizardPage />, "/college/imports/new");
  fireEvent.change(screen.getByLabelText(/CSV file/), { target: { files: [csvFile("people.xlsx")] } });
  fireEvent.click(screen.getByRole("button", { name: "Upload and preview" }));
  expect(await screen.findByText("The file must be a .csv file.")).toBeInTheDocument();
  expect(orgServices.uploadImport).not.toHaveBeenCalled();
});

test("bulk actions: select, confirm, and see a mixed result summary", async () => {
  const m = (id, first) => ({ membershipId: id, userId: 100 + id, username: first.toLowerCase(), firstName: first, lastName: "X", email: `${first}@x.com`, role: "STUDENT", status: "PENDING", registrationNo: "R", departments: [], createdAt: "2026-12-01T00:00:00Z" });
  orgServices.listMembers.mockResolvedValue({ items: [m(1, "Ann"), m(2, "Bob")], nextCursor: null });
  orgServices.bulkMembers.mockResolvedValue({ results: [{ membershipId: 1, ok: true }, { membershipId: 2, ok: false, errorCode: "INVALID_TRANSITION", message: "x" }], okCount: 1, failedCount: 1 });
  renderAt(<MembersView mode="admin" />, "/college/members");
  await screen.findByText("Ann X");
  fireEvent.click(screen.getByLabelText("Select all people on this page"));
  expect(screen.getByText("2 selected")).toBeInTheDocument();
  fireEvent.click(within(screen.getByRole("region", { name: "Bulk actions" })).getByRole("button", { name: "Approve" }));
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Approve" }));
  expect(await screen.findByText("1 of 2 people were changed.")).toBeInTheDocument();
  expect(screen.getByText(/not allowed for the person's current status/)).toBeInTheDocument();
  expect(orgServices.bulkMembers).toHaveBeenCalledWith("APPROVE", [1, 2], "");
});

test("teacher members view has no checkboxes", async () => {
  setSession({ memberships: [membership(1, "Alpha", "TEACHER")], activeOrganisationId: 1 });
  orgServices.listMembers.mockResolvedValue({ items: [{ membershipId: 1, userId: 5, username: "a", firstName: "A", lastName: "B", email: "a@x.com", role: "STUDENT", status: "ACTIVE", departments: [], createdAt: "2026-12-01" }], nextCursor: null });
  renderAt(<MembersView mode="teacher" />, "/teacher/students");
  expect(await screen.findByText("A B")).toBeInTheDocument();
  expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
});

test("email log: Retry is offered only for FAILED emails", async () => {
  const email = (id, status) => ({ id, template: "member-invite", toAddress: `u${id}@x.com`, subject: `S${id}`, status, attempts: 1, providerUsed: "DEV", createdAt: "2026-12-18T09:00:00Z" });
  adminServices.listEmails.mockResolvedValue({ items: [email(1, "FAILED"), email(2, "SENT")], nextCursor: null });
  adminServices.getEmail.mockImplementation(async (id) => ({ email: email(id, id === 1 ? "FAILED" : "SENT"), attempts: [{ attemptNo: 1, provider: "DEV", startedAt: "2026-12-18T09:00:00Z", outcome: "PERMANENT", error: "boom" }] }));
  setSession({ roles: ["ADMIN", "USER"] });
  renderAt(<AdminEmailsPage />, "/admin/emails");
  fireEvent.click(await screen.findByRole("button", { name: /Open email to u1@x.com/ }));
  expect(await screen.findByRole("button", { name: "Retry" })).toBeInTheDocument();
  expect(screen.getByText("Failed for good")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Close dialog" }));
  fireEvent.click(screen.getByRole("button", { name: /Open email to u2@x.com/ }));
  await screen.findByText("S2", { selector: "h2" });
  expect(screen.queryByRole("button", { name: "Retry" })).not.toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Cancel email" })).not.toBeInTheDocument();
});

test("dev mailbox renders the HTML in a sandboxed iframe", async () => {
  adminServices.listDevMailbox.mockResolvedValue({ items: [{ id: 3, toAddress: "a@x.com", subject: "Hello", createdAt: "2026-12-18T09:00:00Z" }], nextCursor: null });
  adminServices.getDevMailboxMessage.mockResolvedValue({ id: 3, toAddress: "a@x.com", fromAddress: "f@x.com", subject: "Hello", bodyHtml: "<p>hi</p><script>1</script>", bodyText: "hi", createdAt: "2026-12-18T09:00:00Z" });
  renderAt(<AdminDevMailboxPage />, "/admin/dev-mailbox");
  fireEvent.click(await screen.findByRole("button", { name: /Open message to a@x.com/ }));
  const frame = await screen.findByTitle("Email preview");
  expect(frame).toHaveAttribute("sandbox", "");
  expect(frame.getAttribute("srcdoc")).toContain("<p>hi</p>");
  fireEvent.click(screen.getByRole("tab", { name: "Text" }));
  await waitFor(() => expect(screen.queryByTitle("Email preview")).not.toBeInTheDocument());
});

test("navigation items per role", () => {
  const links = (k) => navFor(k).map((i) => i.to);
  expect(links("COLLEGE_ADMIN")).toEqual(expect.arrayContaining(["/college/imports", "/college/emails"]));
  expect(links("PLATFORM_ADMIN")).toEqual(expect.arrayContaining(["/admin/emails", "/admin/email-settings", "/admin/dev-mailbox"]));
  expect(links("TEACHER")).not.toContain("/college/imports");
  expect(links("STUDENT")).not.toContain("/admin/emails");
  expect(links("COLLEGE_ADMIN")).not.toContain("/admin/emails");
});

test("dates show in the viewer's local time as YYYY-MM-DD", () => {
  const d = new Date("2026-12-19T09:30:00Z");
  const p = (n) => String(n).padStart(2, "0");
  expect(fmtDateTime("2026-12-19T09:30:00Z")).toBe(`${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}`);
  expect(fmtDateTime(null)).toBe("-");
});
