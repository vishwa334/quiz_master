import React from "react";
import axios from "axios";
import { Route, Routes, useLocation } from "react-router-dom";
import { act, fireEvent, screen, waitFor, within } from "@testing-library/react";
import ForgotPasswordPage from "../pages/ForgotPasswordPage";
import ResetPasswordPage from "../pages/ResetPasswordPage";
import VerifyEmailPage from "../pages/VerifyEmailPage";
import LoginPage from "../pages/LoginPage";
import AppShell from "../components/ui/AppShell";
import VerifyEmailBanner from "../components/account/VerifyEmailBanner";
import NotificationPreferences from "../components/account/NotificationPreferences";
import AdminEmailTemplatesPage from "../pages/admin/AdminEmailTemplatesPage";
import AdminEmailTemplateEditorPage from "../pages/admin/AdminEmailTemplateEditorPage";
import AdminNotificationSettingsPage, { parseOffsets } from "../pages/admin/AdminNotificationSettingsPage";
import AdminContactMessagesPage from "../pages/admin/AdminContactMessagesPage";
import AttemptExam from "../components/exam/AttemptExam";
import { ContactPage } from "../pages/public/ContentPages";
import recoveryServices from "../services/recoveryServices";
import adminServices from "../services/adminServices";
import accountServices from "../services/accountServices";
import examServices from "../services/examServices";
import { getUser } from "../lib/session";
import { renderAt, setSession } from "../testUtils";

jest.mock("axios");
jest.mock("../services/recoveryServices");
jest.mock("../services/adminServices");
jest.mock("../services/accountServices");
jest.mock("../services/examServices");

const apiError = (status, code, message, fields = {}) => Object.assign(new Error(message), { api: { status, code, message, fields } });
const page = (items, nextCursor = null) => ({ items, nextCursor });
const Where = () => { const l = useLocation(); return <div data-testid="where">{l.pathname}</div>; };

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  axios.get.mockRejectedValue(new Error("down"));
  setSession({ roles: ["ADMIN"] });
});

describe("Forgot password", () => {
  test("login page links to it", () => {
    localStorage.clear();
    renderAt(<LoginPage />, "/login");
    expect(screen.getByRole("link", { name: /Forgot your password/ })).toHaveAttribute("href", "/forgot-password");
  });

  test("shows the same confirmation after sending, without saying whether the account exists", async () => {
    recoveryServices.forgotPassword.mockResolvedValue({ status: "ACCEPTED" });
    renderAt(<ForgotPasswordPage />, "/forgot-password");
    fireEvent.change(screen.getByLabelText(/Username or email/), { target: { value: "nobody" } });
    fireEvent.click(screen.getByRole("button", { name: "Send reset link" }));
    expect(await screen.findByText(/If an account matches/)).toBeInTheDocument();
    expect(recoveryServices.forgotPassword).toHaveBeenCalledWith("nobody");
  });

  test("a rate limit is explained", async () => {
    recoveryServices.forgotPassword.mockRejectedValue(apiError(429, "RATE_LIMITED", "x"));
    renderAt(<ForgotPasswordPage />, "/forgot-password");
    fireEvent.change(screen.getByLabelText(/Username or email/), { target: { value: "a" } });
    fireEvent.click(screen.getByRole("button", { name: "Send reset link" }));
    expect(await screen.findByText(/Too many requests/)).toBeInTheDocument();
  });
});

describe("Reset password", () => {
  const renderReset = (url) => renderAt(<Routes><Route path="/reset-password" element={<ResetPasswordPage />} /><Route path="/login" element={<Where />} /></Routes>, url);

  test("checks the length and the confirmation before sending", async () => {
    renderReset("/reset-password?token=abc");
    fireEvent.change(screen.getByLabelText(/^New password/), { target: { value: "short" } });
    fireEvent.change(screen.getByLabelText(/Confirm new password/), { target: { value: "other" } });
    fireEvent.click(screen.getByRole("button", { name: "Change password" }));
    expect(await screen.findByText("Use 8 to 72 characters")).toBeInTheDocument();
    expect(screen.getByText("Passwords do not match")).toBeInTheDocument();
    expect(recoveryServices.resetPassword).not.toHaveBeenCalled();
  });

  test("success sends the token and goes to login; the token is never on the page", async () => {
    recoveryServices.resetPassword.mockResolvedValue({ status: "PASSWORD_RESET" });
    const { container } = renderReset("/reset-password?token=secret-token-123");
    expect(container.textContent).not.toContain("secret-token-123");
    fireEvent.change(screen.getByLabelText(/^New password/), { target: { value: "a-long-new-password" } });
    fireEvent.change(screen.getByLabelText(/Confirm new password/), { target: { value: "a-long-new-password" } });
    fireEvent.click(screen.getByRole("button", { name: "Change password" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/login"));
    expect(recoveryServices.resetPassword).toHaveBeenCalledWith("secret-token-123", "a-long-new-password");
  });

  test("an invalid or used token offers a new link", async () => {
    recoveryServices.resetPassword.mockRejectedValue(apiError(400, "TOKEN_INVALID", "bad"));
    renderReset("/reset-password?token=old");
    fireEvent.change(screen.getByLabelText(/^New password/), { target: { value: "a-long-new-password" } });
    fireEvent.change(screen.getByLabelText(/Confirm new password/), { target: { value: "a-long-new-password" } });
    fireEvent.click(screen.getByRole("button", { name: "Change password" }));
    expect(await screen.findByText(/not valid any more/)).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Ask for a new link" })).toHaveAttribute("href", "/forgot-password");
  });

  test("no token in the address shows the invalid-link message at once", () => {
    renderReset("/reset-password");
    expect(screen.getByText(/not valid any more/)).toBeInTheDocument();
  });
});

describe("Verify email", () => {
  const renderVerify = (url) => renderAt(<Routes><Route path="/verify-email" element={<VerifyEmailPage />} /></Routes>, url);

  test("confirms once and clears the banner flag of a signed-in person", async () => {
    setSession({ roles: ["USER"] });
    localStorage.setItem("emailVerified", "false");
    recoveryServices.verifyEmail.mockResolvedValue({ status: "VERIFIED" });
    renderVerify("/verify-email?token=t1");
    expect(await screen.findByText(/email address is verified/)).toBeInTheDocument();
    expect(recoveryServices.verifyEmail).toHaveBeenCalledTimes(1);
    expect(localStorage.getItem("emailVerified")).toBe("true");
  });

  test("an invalid token is explained", async () => {
    recoveryServices.verifyEmail.mockRejectedValue(apiError(400, "TOKEN_INVALID", "bad"));
    renderVerify("/verify-email?token=t2");
    expect(await screen.findByText(/not valid any more/)).toBeInTheDocument();
  });
});

describe("Unverified banner", () => {
  test("shows in the app shell only when the email is not verified", async () => {
    accountServices.fetchMe.mockResolvedValue({ user: getUser(), memberships: [], activeOrganisationId: null, mustChangePassword: false, emailVerified: false });
    renderAt(<AppShell><p>content</p></AppShell>, "/profile");
    expect(await screen.findByRole("region", { name: "Verify your email" })).toBeInTheDocument();
  });

  test("a verified person sees no banner (and an older session is not nagged)", async () => {
    accountServices.fetchMe.mockResolvedValue({ user: getUser(), memberships: [], activeOrganisationId: null, mustChangePassword: false, emailVerified: true });
    renderAt(<AppShell><p>content</p></AppShell>, "/profile");
    await screen.findByText("content");
    expect(screen.queryByRole("region", { name: "Verify your email" })).not.toBeInTheDocument();
  });

  test("Resend sends a link, then waits before the next one", async () => {
    jest.useFakeTimers();
    recoveryServices.requestVerification.mockResolvedValue({ status: "SENT" });
    renderAt(<VerifyEmailBanner />);
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: "Resend link" })); });
    expect(await screen.findByText(/sent a new link/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /Resend in 60s/ })).toBeDisabled();
    for (let i = 0; i < 61; i += 1) await act(async () => { jest.advanceTimersByTime(1000); });
    expect(screen.getByRole("button", { name: "Resend link" })).toBeEnabled();
    jest.useRealTimers();
  });

  test("ALREADY_VERIFIED updates the session; RATE_LIMITED asks to wait", async () => {
    localStorage.setItem("emailVerified", "false");
    recoveryServices.requestVerification.mockRejectedValueOnce(apiError(409, "ALREADY_VERIFIED", "x"));
    renderAt(<VerifyEmailBanner />);
    fireEvent.click(screen.getByRole("button", { name: "Resend link" }));
    await waitFor(() => expect(localStorage.getItem("emailVerified")).toBe("true"));
    recoveryServices.requestVerification.mockRejectedValueOnce(apiError(429, "RATE_LIMITED", "x"));
    fireEvent.click(screen.getByRole("button", { name: "Resend link" }));
    expect(await screen.findByText(/Too many requests/)).toBeInTheDocument();
  });
});

describe("Starting a quiz without a verified email", () => {
  test("shows the friendly message for 409 EMAIL_NOT_VERIFIED", async () => {
    setSession({ roles: ["USER"] });
    examServices.startAttempt.mockRejectedValue(apiError(409, "EMAIL_NOT_VERIFIED", "raw server text"));
    renderAt(<AttemptExam quizId="7" quizTitle="Mixed" />);
    await act(async () => { fireEvent.click(screen.getByRole("button", { name: /Start exam|Resume exam/ })); });
    expect(await screen.findByRole("alert")).toHaveTextContent(/verify your email address before you start/);
  });
});

describe("Notification settings on the profile", () => {
  const prefs = () => [
    { category: "QUIZ_ASSIGNED", label: "Quiz assigned", description: "When a quiz is assigned to you.", enabled: true, locked: false, reason: null },
    { category: "EXAM_REMINDER", label: "Exam reminder", description: "Before an exam opens.", enabled: true, locked: false, reason: null },
    { category: "RESULT_PUBLISHED", label: "Result published", description: "When your result is out.", enabled: true, locked: true, reason: "Results are always emailed." },
  ];

  test("critical rows are locked with their reason; optional ones can be saved", async () => {
    recoveryServices.getPreferences.mockResolvedValue(prefs());
    recoveryServices.savePreferences.mockResolvedValue(prefs().map((p) => (p.category === "EXAM_REMINDER" ? { ...p, enabled: false } : p)));
    renderAt(<NotificationPreferences />);
    const locked = await screen.findByRole("checkbox", { name: "Result published" });
    expect(locked).toBeDisabled();
    expect(screen.getByText(/Results are always emailed/)).toBeInTheDocument();
    const save = screen.getByRole("button", { name: "Save settings" });
    expect(save).toBeDisabled();
    fireEvent.click(screen.getByRole("checkbox", { name: "Exam reminder" }));
    fireEvent.click(save);
    await waitFor(() => expect(recoveryServices.savePreferences).toHaveBeenCalledWith([
      { category: "QUIZ_ASSIGNED", enabled: true }, { category: "EXAM_REMINDER", enabled: false },
    ]));
  });
});

describe("Admin email templates", () => {
  const item = (o = {}) => ({ key: "exam-reminder", label: "Exam reminder", description: "Sent before an exam", critical: false, customised: false, version: null, updatedAt: null, ...o });
  const full = (o = {}) => ({
    ...item({ customised: true, version: 3 }), subject: "Exam soon", html: "<p>Hi {{name}}</p>", text: "Hi {{name}}",
    defaultSubject: "d", defaultHtml: "d", defaultText: "d",
    placeholders: [{ name: "name", description: "Student name", sample: "Asha" }], ...o,
  });
  const renderEditor = () => renderAt(<Routes><Route path="/admin/email-templates/:key" element={<AdminEmailTemplateEditorPage />} /></Routes>, "/admin/email-templates/exam-reminder");

  test("lists templates in the shared Grid/Table view", async () => {
    adminServices.listEmailTemplates.mockResolvedValue([item(), item({ key: "password-reset", label: "Password reset", critical: true })]);
    renderAt(<AdminEmailTemplatesPage />);
    expect(await screen.findByText("Password reset")).toBeInTheDocument();
    expect(screen.getByRole("group", { name: "View" })).toBeInTheDocument();
    expect(screen.getByText("Always sent")).toBeInTheDocument();
    expect(screen.getByRole("link", { name: "Edit template Exam reminder" })).toHaveAttribute("href", "/admin/email-templates/exam-reminder");
  });

  test("preview renders in a sandboxed iframe and follows the typed text", async () => {
    adminServices.getEmailTemplate.mockResolvedValue(full());
    adminServices.listEmailTemplateHistory.mockResolvedValue(page([]));
    adminServices.previewEmailTemplate.mockResolvedValue({ subject: "Exam soon", html: "<p>Hi Asha</p><script>alert(1)</script>", text: "Hi Asha" });
    renderEditor();
    const frame = await screen.findByTitle("Email preview");
    expect(frame).toHaveAttribute("sandbox", "");
    expect(frame.getAttribute("srcdoc")).toContain("Hi Asha");
    expect(screen.getByText("{{name}}", { selector: "code" })).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText(/^Subject/), { target: { value: "New subject" } });
    await waitFor(() => expect(adminServices.previewEmailTemplate).toHaveBeenLastCalledWith("exam-reminder", expect.objectContaining({ subject: "New subject" })));
  });

  test("saves with the loaded version; a stale save explains and offers reload", async () => {
    adminServices.getEmailTemplate.mockResolvedValue(full());
    adminServices.listEmailTemplateHistory.mockResolvedValue(page([]));
    adminServices.previewEmailTemplate.mockResolvedValue({ subject: "s", html: "<p>x</p>", text: "" });
    adminServices.saveEmailTemplate.mockRejectedValue(apiError(409, "STALE_TEMPLATE", "changed"));
    renderEditor();
    fireEvent.change(await screen.findByLabelText(/^Subject/), { target: { value: "Changed" } });
    fireEvent.click(screen.getByRole("button", { name: "Save template" }));
    expect(await screen.findByText(/changed by someone else/)).toBeInTheDocument();
    expect(adminServices.saveEmailTemplate).toHaveBeenCalledWith("exam-reminder", expect.objectContaining({ subject: "Changed", version: 3 }));
    expect(screen.getByRole("button", { name: "Reload the latest version" })).toBeInTheDocument();
  });

  test("field errors show next to the field", async () => {
    adminServices.getEmailTemplate.mockResolvedValue(full());
    adminServices.listEmailTemplateHistory.mockResolvedValue(page([]));
    adminServices.previewEmailTemplate.mockResolvedValue({ subject: "s", html: "<p>x</p>", text: "" });
    adminServices.saveEmailTemplate.mockRejectedValue(apiError(400, "VALIDATION_FAILED", "bad", { html: "Unknown placeholder {{foo}}" }));
    renderEditor();
    fireEvent.change(await screen.findByLabelText(/^Subject/), { target: { value: "Changed" } });
    fireEvent.click(screen.getByRole("button", { name: "Save template" }));
    expect(await screen.findByText("Unknown placeholder {{foo}}")).toBeInTheDocument();
  });

  test("reset asks first, then restores the built-in text; history lists versions", async () => {
    adminServices.getEmailTemplate.mockResolvedValue(full());
    adminServices.listEmailTemplateHistory.mockResolvedValue(page([{ id: 1, version: 3, action: "SAVE", subject: "Exam soon", html: "h", text: "t", changedAt: "2026-12-19T10:00:00Z" }]));
    adminServices.previewEmailTemplate.mockResolvedValue({ subject: "s", html: "<p>x</p>", text: "" });
    adminServices.resetEmailTemplate.mockResolvedValue(full({ customised: false, version: null, subject: "Built-in" }));
    renderEditor();
    expect(await screen.findByText("v3")).toBeInTheDocument();
    fireEvent.click(await screen.findByRole("button", { name: "Reset to built-in" }));
    expect(adminServices.resetEmailTemplate).not.toHaveBeenCalled();
    const dialog = screen.getByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Reset" }));
    await waitFor(() => expect(adminServices.resetEmailTemplate).toHaveBeenCalledWith("exam-reminder"));
    await waitFor(() => expect(screen.getByLabelText(/^Subject/)).toHaveValue("Built-in"));
  });
});

describe("Admin notification settings", () => {
  test("parses reminder times", () => {
    expect(parseOffsets("PT24H, pt1h").list).toEqual(["PT24H", "PT1H"]);
    expect(parseOffsets("").list).toEqual([]);
    expect(parseOffsets("24 hours").error).toMatch(/not a valid time/);
  });

  test("loads and saves the three settings", async () => {
    adminServices.getNotificationSettings.mockResolvedValue({ requireVerifiedEmailToAttempt: false, examReminderOffsets: ["PT24H", "PT1H"], contactFormEnabled: true });
    adminServices.saveNotificationSettings.mockImplementation(async (b) => b);
    renderAt(<AdminNotificationSettingsPage />);
    const offsets = await screen.findByLabelText(/Exam reminder times/);
    expect(offsets).toHaveValue("PT24H, PT1H");
    fireEvent.click(screen.getByLabelText(/Require a verified email/));
    fireEvent.change(offsets, { target: { value: "PT48H, PT30M" } });
    fireEvent.click(screen.getByLabelText(/Contact form on the public/));
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    await waitFor(() => expect(adminServices.saveNotificationSettings).toHaveBeenCalledWith({ requireVerifiedEmailToAttempt: true, examReminderOffsets: ["PT48H", "PT30M"], contactFormEnabled: false }));
  });

  test("a bad reminder time is refused before sending", async () => {
    adminServices.getNotificationSettings.mockResolvedValue({ requireVerifiedEmailToAttempt: false, examReminderOffsets: [], contactFormEnabled: true });
    renderAt(<AdminNotificationSettingsPage />);
    fireEvent.change(await screen.findByLabelText(/Exam reminder times/), { target: { value: "soon" } });
    fireEvent.click(screen.getByRole("button", { name: "Save settings" }));
    expect(await screen.findByRole("alert")).toHaveTextContent(/not a valid time/);
    expect(adminServices.saveNotificationSettings).not.toHaveBeenCalled();
  });
});

describe("Public contact form", () => {
  const fill = () => {
    fireEvent.change(screen.getByLabelText(/Your name/), { target: { value: "Asha" } });
    fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "asha@example.com" } });
    fireEvent.change(screen.getByLabelText(/^Subject/), { target: { value: "Hello" } });
    fireEvent.change(screen.getByLabelText(/^Message/), { target: { value: "A question" } });
  };

  test("is hidden while switched off", async () => {
    recoveryServices.contactStatus.mockResolvedValue({ enabled: false });
    renderAt(<ContactPage />, "/contact");
    await waitFor(() => expect(recoveryServices.contactStatus).toHaveBeenCalled());
    expect(screen.queryByRole("form", { name: "Contact form" })).not.toBeInTheDocument();
    expect(screen.queryByText("Send us a message")).not.toBeInTheDocument();
  });

  test("sends the message with an empty honeypot and shows the thank-you state", async () => {
    recoveryServices.contactStatus.mockResolvedValue({ enabled: true });
    recoveryServices.sendContact.mockResolvedValue({ status: "RECEIVED" });
    renderAt(<ContactPage />, "/contact");
    await screen.findByRole("form", { name: "Contact form" });
    expect(screen.getByTestId("contact-honeypot").closest("[aria-hidden='true']")).toBeInTheDocument();
    fill();
    fireEvent.click(screen.getByRole("button", { name: "Send message" }));
    expect(await screen.findByText(/Your message has been sent/)).toBeInTheDocument();
    expect(recoveryServices.sendContact).toHaveBeenCalledWith({ name: "Asha", email: "asha@example.com", subject: "Hello", message: "A question", website: "" });
  });

  test("checks required fields and handles the rate limit and a switch-off", async () => {
    recoveryServices.contactStatus.mockResolvedValue({ enabled: true });
    renderAt(<ContactPage />, "/contact");
    await screen.findByRole("form", { name: "Contact form" });
    fireEvent.click(screen.getByRole("button", { name: "Send message" }));
    expect(await screen.findByText("Enter your name.")).toBeInTheDocument();
    expect(recoveryServices.sendContact).not.toHaveBeenCalled();
    fill();
    recoveryServices.sendContact.mockRejectedValueOnce(apiError(429, "RATE_LIMITED", "x"));
    fireEvent.click(screen.getByRole("button", { name: "Send message" }));
    expect(await screen.findByText(/Too many messages/)).toBeInTheDocument();
    recoveryServices.sendContact.mockRejectedValueOnce(apiError(404, "CONTACT_DISABLED", "off"));
    fireEvent.click(screen.getByRole("button", { name: "Send message" }));
    await waitFor(() => expect(screen.queryByRole("form", { name: "Contact form" })).not.toBeInTheDocument());
  });
});

describe("Admin contact messages", () => {
  const msg = (id, status = "NEW") => ({ id, name: "Asha", email: "asha@example.com", subject: `Subject ${id}`, message: `Body ${id}`, status, createdAt: "2026-12-19T10:00:00Z" });

  test("lists with Grid/Table, filters by status and pages by cursor", async () => {
    adminServices.listContactMessages.mockImplementation(async (p) => (p.cursor ? page([msg(1, "READ")]) : page([msg(2)], 2)));
    renderAt(<AdminContactMessagesPage />);
    expect(await screen.findByText("Subject 2")).toBeInTheDocument();
    expect(screen.getByRole("group", { name: "View" })).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: /Load more/ }));
    expect(await screen.findByText("Subject 1")).toBeInTheDocument();
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "ARCHIVED" } });
    await waitFor(() => expect(adminServices.listContactMessages).toHaveBeenLastCalledWith(expect.objectContaining({ status: "ARCHIVED", cursor: null })));
  });

  test("opening a new message marks it read; archive moves it", async () => {
    adminServices.listContactMessages.mockResolvedValue(page([msg(2)]));
    adminServices.setContactMessageStatus.mockImplementation(async (id, status) => msg(id, status));
    renderAt(<AdminContactMessagesPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Subject 2" }));
    await waitFor(() => expect(adminServices.setContactMessageStatus).toHaveBeenCalledWith(2, "READ"));
    expect(await screen.findByText("Body 2")).toBeInTheDocument();
    fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Archive" }));
    await waitFor(() => expect(adminServices.setContactMessageStatus).toHaveBeenCalledWith(2, "ARCHIVED"));
  });
});
