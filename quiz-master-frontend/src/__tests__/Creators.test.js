import React from "react";
import { screen, fireEvent, waitFor, within } from "@testing-library/react";
import { Routes, Route, useLocation } from "react-router-dom";
import CreateCreatorPage from "../pages/creator/CreateCreatorPage";
import CreatorProfilePage from "../pages/creator/CreatorProfilePage";
import CreatorLinkPage from "../pages/creator/CreatorLinkPage";
import CreatorDashboardPage from "../pages/creator/CreatorDashboardPage";
import PublicCreatorPage from "../pages/creator/PublicCreatorPage";
import AdminCreatorsPage from "../pages/admin/AdminCreatorsPage";
import ChooseWorkspacePage from "../pages/ChooseWorkspacePage";
import LoginPage from "../pages/LoginPage";
import AvatarMenu from "../components/ui/AvatarMenu";
import creatorServices from "../services/creatorServices";
import accountServices from "../services/accountServices";
import authServices from "../services/authServices";
import { saveSession } from "../lib/session";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/creatorServices");
jest.mock("../services/accountServices");
jest.mock("../services/authServices");

const apiError = (status, code, message, extra = {}) => Object.assign(new Error(message), { api: { status, code, message, fields: {}, data: {}, ...extra } });
const creatorMembership = (id = 9, name = "Asha Rao") => ({ ...membership(id, name, "CREATOR"), organisationType: "INDIVIDUAL", organisationSlug: "asha-rao" });
const college = (id, name, role) => ({ ...membership(id, name, role), organisationType: "COLLEGE" });
const profile = (o = {}) => ({
  slug: "asha-rao", publicPath: "/creator/asha-rao", displayName: "Asha Rao", bio: "", photoKey: null, photoUrl: null, qualifications: "", subjects: [],
  links: { website: null, youtube: null, linkedin: null }, canChangeSlug: true, slugNextChangeAt: null, memberSince: "2026-12-01", ...o,
});
const Where = () => <p data-testid="where">{useLocation().pathname}</p>;
const WAIT = { timeout: 3000 };

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
});

describe("create creator profile", () => {
  beforeEach(() => {
    setSession({ memberships: [college(1, "Alpha College", "TEACHER")], activeOrganisationId: 1 });
    creatorServices.slugSuggestion.mockResolvedValue({ slug: "asha-rao", available: true });
  });
  const mount = () => renderAt(<Routes><Route path="/become-a-creator/start" element={<CreateCreatorPage />} /><Route path="*" element={<Where />} /></Routes>, "/become-a-creator/start");

  test("suggests a link, reports taken / reserved / available, then creates and switches the session", async () => {
    creatorServices.slugAvailable.mockImplementation(async (slug) => {
      if (slug === "taken-one") return { available: false, reason: "TAKEN", message: "That link is already taken" };
      if (slug === "admin") return { available: false, reason: "RESERVED", message: "That link is reserved" };
      return { available: true };
    });
    creatorServices.becomeCreator.mockResolvedValue({ organisationId: 9, slug: "fresh-link", jwtToken: "new-token" });
    accountServices.fetchMe.mockResolvedValue({ user: { userId: 1, firstName: "Asha", roles: [{ roleName: "USER" }] }, memberships: [college(1, "Alpha College", "TEACHER"), creatorMembership(9)], activeOrganisationId: 9, mustChangePassword: false });
    mount();

    const link = screen.getByLabelText(/Public link/);
    await waitFor(() => expect(link).toHaveValue("asha-rao"));
    expect(creatorServices.slugSuggestion).toHaveBeenCalledWith("Asha Rao");

    fireEvent.change(link, { target: { value: "Taken-One" } }); // lowercased on the way in
    expect(link).toHaveValue("taken-one");
    expect(await screen.findByText("That link is already taken", {}, WAIT)).toBeInTheDocument();

    fireEvent.change(link, { target: { value: "admin" } });
    expect(await screen.findByText("That link is reserved", {}, WAIT)).toBeInTheDocument();

    fireEvent.change(link, { target: { value: "fresh-link" } });
    expect(await screen.findByText("This link is available.", {}, WAIT)).toBeInTheDocument();
    expect(screen.getByText(/Your page:/)).toHaveTextContent("/creator/fresh-link");

    fireEvent.click(screen.getByRole("button", { name: "Create my creator profile" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/creator/dashboard"));
    expect(creatorServices.becomeCreator).toHaveBeenCalledWith({ displayName: "Asha Rao", slug: "fresh-link" });
    expect(JSON.parse(localStorage.getItem("jwtToken"))).toBe("new-token");
    expect(JSON.parse(localStorage.getItem("activeOrganisationId"))).toBe(9);
    expect(JSON.parse(localStorage.getItem("memberships"))).toHaveLength(2);
  });

  test("does not submit a taken link", async () => {
    creatorServices.slugAvailable.mockResolvedValue({ available: false, reason: "TAKEN", message: "Taken!" });
    mount();
    await screen.findByText("Taken!", {}, WAIT);
    fireEvent.click(screen.getByRole("button", { name: "Create my creator profile" }));
    expect(await screen.findByText("Choose a link that is available")).toBeInTheDocument();
    expect(creatorServices.becomeCreator).not.toHaveBeenCalled();
  });

  test("shows a server rejection (link taken at the last moment)", async () => {
    creatorServices.slugAvailable.mockResolvedValue({ available: true });
    creatorServices.becomeCreator.mockRejectedValue(apiError(409, "SLUG_TAKEN", "This link was just taken"));
    mount();
    await screen.findByText("This link is available.", {}, WAIT);
    fireEvent.click(screen.getByRole("button", { name: "Create my creator profile" }));
    expect(await screen.findByText("This link was just taken")).toBeInTheDocument();
  });
});

describe("creator profile editor", () => {
  beforeEach(() => {
    setSession({ memberships: [creatorMembership()], activeOrganisationId: 9 });
  });

  test("validates links and name in the browser, then sends the full form", async () => {
    creatorServices.getProfile.mockResolvedValue(profile({ bio: "Hello", subjects: ["Maths"] }));
    creatorServices.updateProfile.mockImplementation(async (b) => profile({ ...b, photoKey: null }));
    renderAt(<CreatorProfilePage />);
    const name = await screen.findByLabelText(/Display name/);
    expect(screen.getByText("5 of 1000 characters")).toBeInTheDocument();

    fireEvent.change(name, { target: { value: "  " } });
    fireEvent.change(screen.getByLabelText("Website"), { target: { value: "http://insecure.example" } });
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    expect(await screen.findByText("Enter the name learners will see")).toBeInTheDocument();
    expect(screen.getByText("Start the address with https://")).toBeInTheDocument();
    expect(creatorServices.updateProfile).not.toHaveBeenCalled();

    fireEvent.change(name, { target: { value: "Asha R." } });
    fireEvent.change(screen.getByLabelText("Website"), { target: { value: "https://asha.example" } });
    fireEvent.change(screen.getByLabelText("Qualifications"), { target: { value: "MSc Maths" } });
    const tags = screen.getByLabelText("Subjects");
    fireEvent.change(tags, { target: { value: "Physics" } });
    fireEvent.keyDown(tags, { key: "Enter" });
    fireEvent.change(tags, { target: { value: "physics" } }); // duplicate, ignoring case
    fireEvent.keyDown(tags, { key: "Enter" });
    expect(screen.getByText("That tag is already added.")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    await waitFor(() => expect(creatorServices.updateProfile).toHaveBeenCalledTimes(1));
    expect(creatorServices.updateProfile).toHaveBeenCalledWith({
      displayName: "Asha R.", bio: "Hello", photoKey: "", qualifications: "MSc Maths", subjects: ["Maths", "Physics"],
      links: { website: "https://asha.example", youtube: "", linkedin: "" },
    });
  });

  test("subjects stop at 10 tags", async () => {
    creatorServices.getProfile.mockResolvedValue(profile({ subjects: Array.from({ length: 10 }, (_, i) => `S${i}`) }));
    renderAt(<CreatorProfilePage />);
    const tags = await screen.findByLabelText("Subjects");
    expect(tags).toBeDisabled();
  });

  test("shows server field errors, including links.website", async () => {
    creatorServices.getProfile.mockResolvedValue(profile());
    creatorServices.updateProfile.mockRejectedValue(apiError(400, "VALIDATION_FAILED", "Please fix the highlighted fields", { fields: { "links.website": "must be a public https address" } }));
    renderAt(<CreatorProfilePage />);
    await screen.findByLabelText(/Display name/);
    fireEvent.click(screen.getByRole("button", { name: "Save profile" }));
    expect(await screen.findByText("must be a public https address")).toBeInTheDocument();
  });
});

describe("creator dashboard and link settings", () => {
  beforeEach(() => setSession({ memberships: [creatorMembership()], activeOrganisationId: 9 }));

  test("dashboard shows completeness, the public link, quizzes and earnings links", async () => {
    creatorServices.getProfile.mockResolvedValue(profile({ bio: "Hi" }));
    renderAt(<CreatorDashboardPage />);
    expect(await screen.findByText("33% complete")).toBeInTheDocument();
    expect(screen.getByTestId("public-link")).toHaveTextContent("/creator/asha-rao");
    expect(screen.getByRole("link", { name: "Manage quizzes" })).toHaveAttribute("href", "/manage/quizzes");
    expect(screen.getByRole("link", { name: "Open earnings" })).toHaveAttribute("href", "/creator/earnings");
  });

  test("link change that is too soon shows the next allowed date", async () => {
    creatorServices.getProfile.mockResolvedValue(profile());
    creatorServices.slugAvailable.mockResolvedValue({ available: true });
    creatorServices.changeSlug.mockRejectedValue(apiError(409, "SLUG_CHANGE_TOO_SOON", "too soon", { data: { nextChangeAt: "2027-01-15" } }));
    renderAt(<CreatorLinkPage />);
    fireEvent.change(await screen.findByLabelText(/Public link/), { target: { value: "new-link" } });
    await screen.findByText("This link is available.", {}, WAIT);
    fireEvent.click(screen.getByRole("button", { name: "Change link" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.click(within(dialog).getByRole("button", { name: "Change link" }));
    expect(await screen.findByText(/You can change it again on 2027-01-15/)).toBeInTheDocument();
  });

  test("link settings show the next allowed date instead of the form while locked", async () => {
    creatorServices.getProfile.mockResolvedValue(profile({ canChangeSlug: false, slugNextChangeAt: "2027-02-01" }));
    renderAt(<CreatorLinkPage />);
    expect(await screen.findByText("2027-02-01")).toBeInTheDocument();
    expect(screen.queryByLabelText(/Public link/)).not.toBeInTheDocument();
  });
});

describe("public creator page", () => {
  const mount = (path) => renderAt(<Routes><Route path="/creator/:slug" element={<PublicCreatorPage />} /></Routes>, path);
  const view = { slug: "new-link", displayName: "Asha Rao", bio: "Maths coach", photoUrl: null, qualifications: "MSc", subjects: ["Maths"], links: { website: "https://asha.example", youtube: null, linkedin: null }, memberSince: "2026-12-01" };

  test("an old link redirects to the new one", async () => {
    creatorServices.getPublic.mockImplementation(async (slug) => (slug === "old-link" ? { redirectTo: "new-link" } : view));
    mount("/creator/old-link");
    expect(await screen.findByRole("heading", { name: "Asha Rao" })).toBeInTheDocument();
    expect(creatorServices.getPublic).toHaveBeenNthCalledWith(1, "old-link");
    expect(creatorServices.getPublic).toHaveBeenNthCalledWith(2, "new-link");
    await waitFor(() => expect(document.title).toContain("Asha Rao"));
    const a = screen.getByRole("link", { name: "Website" });
    expect(a).toHaveAttribute("rel", "noopener noreferrer nofollow");
    expect(a).toHaveAttribute("target", "_blank");
    expect(screen.getByText("Creator since 2026-12-01")).toBeInTheDocument();
  });

  test("a suspended creator shows a friendly 'not available' page", async () => {
    creatorServices.getPublic.mockRejectedValue(apiError(404, "CREATOR_UNAVAILABLE", "This creator is not available"));
    mount("/creator/gone");
    expect(await screen.findByRole("heading", { name: "This creator page is not available" })).toBeInTheDocument();
  });

  test("an unknown link shows not found", async () => {
    creatorServices.getPublic.mockRejectedValue(apiError(404, "NOT_FOUND", "Not found"));
    mount("/creator/nobody");
    expect(await screen.findByRole("heading", { name: "Page not found" })).toBeInTheDocument();
  });
});

describe("workspaces", () => {
  test("avatar menu lists the college and the creator workspace with their type", () => {
    setSession({ memberships: [college(1, "Alpha College", "TEACHER"), creatorMembership(9, "Asha Rao")], activeOrganisationId: 9 });
    renderAt(<AvatarMenu />);
    fireEvent.click(screen.getByRole("button", { name: /account menu/i }));
    expect(screen.getByText("Switch workspace")).toBeInTheDocument();
    const alpha = screen.getByRole("menuitemradio", { name: /Alpha College/ });
    const mine = screen.getByRole("menuitemradio", { name: /Asha Rao/ });
    expect(alpha).toHaveTextContent("College");
    expect(mine).toHaveTextContent("Creator");
    expect(mine).toHaveAttribute("aria-checked", "true");
    expect(screen.getAllByText("Creator").length).toBeGreaterThan(1); // role badge + the workspace label
    expect(screen.getByRole("menuitem", { name: "My dashboard" })).toHaveAttribute("href", "/creator/dashboard");
  });

  test("chooser appears after login when no workspace is active, and switching opens that dashboard", async () => {
    const data = {
      jwtToken: "t", mustChangePassword: false, activeOrganisationId: null,
      user: { userId: 1, firstName: "Asha", username: "asha", roles: [{ roleName: "USER" }] },
      memberships: [college(1, "Alpha College", "TEACHER"), creatorMembership(9)],
    };
    authServices.login.mockImplementation(async () => { saveSession(data); return data; });
    accountServices.switchOrganisation.mockResolvedValue({ jwtToken: "t2", activeOrganisationId: 9 });
    renderAt(
      <Routes>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/choose-workspace" element={<ChooseWorkspacePage />} />
        <Route path="/creator/dashboard" element={<Where />} />
      </Routes>,
      "/login"
    );
    fireEvent.change(screen.getByLabelText(/Username or email/), { target: { value: "asha" } });
    fireEvent.change(screen.getByLabelText(/^Password/), { target: { value: "secret123" } });
    fireEvent.click(screen.getByRole("button", { name: "Log in" }));
    expect(await screen.findByRole("heading", { name: "Where do you want to continue?" })).toBeInTheDocument();
    expect(screen.getByText("College")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Continue to Asha Rao" }));
    await waitFor(() => expect(screen.getByTestId("where")).toHaveTextContent("/creator/dashboard"));
    expect(accountServices.switchOrganisation).toHaveBeenCalledWith(9);
    expect(JSON.parse(localStorage.getItem("activeOrganisationId"))).toBe(9);
  });
});

describe("platform admin: creators", () => {
  const row = (o = {}) => ({ id: 9, displayName: "Asha Rao", slug: "asha-rao", ownerUsername: "asha", ownerEmail: "asha@example.com", status: "ACTIVE", statusReason: null, createdAt: "2026-12-01T10:00:00Z", ...o });
  beforeEach(() => setSession({ roles: ["ADMIN", "USER"] }));

  test("suspend asks for a reason, updates the row, then reactivate is offered", async () => {
    creatorServices.adminList.mockResolvedValue({ items: [row()], nextCursor: null });
    creatorServices.adminSuspend.mockResolvedValue(row({ status: "SUSPENDED", statusReason: "spam" }));
    creatorServices.adminReactivate.mockResolvedValue(row());
    renderAt(<AdminCreatorsPage />);
    expect(await screen.findByText("asha@example.com")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Asha Rao" }));
    fireEvent.click(screen.getByRole("menuitem", { name: "Suspend Asha Rao" }));
    const dialog = await screen.findByRole("dialog");
    fireEvent.change(within(dialog).getByLabelText(/Reason/), { target: { value: "spam" } });
    fireEvent.click(within(dialog).getByRole("button", { name: "Suspend creator" }));
    await waitFor(() => expect(creatorServices.adminSuspend).toHaveBeenCalledWith(9, "spam"));
    expect(await screen.findByText("Suspended")).toBeInTheDocument();
    fireEvent.click(screen.getByRole("button", { name: "Actions for Asha Rao" }));
    expect(screen.getByRole("menuitem", { name: "Reactivate Asha Rao" })).toBeInTheDocument();
    expect(screen.queryByRole("menuitem", { name: "Suspend Asha Rao" })).not.toBeInTheDocument();
  });

  test("filters by status and search through the list call", async () => {
    creatorServices.adminList.mockResolvedValue({ items: [], nextCursor: null });
    renderAt(<AdminCreatorsPage />);
    await screen.findByText("No creators found");
    fireEvent.change(screen.getByLabelText("Status"), { target: { value: "SUSPENDED" } });
    await waitFor(() => expect(creatorServices.adminList).toHaveBeenLastCalledWith(expect.objectContaining({ status: "SUSPENDED" })));
  });
});
