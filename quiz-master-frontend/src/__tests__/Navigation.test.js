import React from "react";
import { screen, within } from "@testing-library/react";
import AppShell, { navFor } from "../components/ui/AppShell";
import AvatarMenu from "../components/ui/AvatarMenu";
import { dashboardPath } from "../lib/session";
import accountServices from "../services/accountServices";
import { renderAt, setSession, membership } from "../testUtils";
import { fireEvent } from "@testing-library/react";

jest.mock("../services/accountServices");

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  accountServices.fetchMe.mockReturnValue(new Promise(() => {}));
});

const links = (roleKey) => navFor(roleKey).map((i) => i.to);

test("each role gets its own menu", () => {
  expect(links("PLATFORM_ADMIN")).toEqual(expect.arrayContaining(["/admin/dashboard", "/admin/colleges", "/admin/applications", "/admin/users", "/admin/audit-log", "/admin/website", "/adminCategories"]));
  expect(links("COLLEGE_ADMIN")).toEqual(expect.arrayContaining(["/college/dashboard", "/college/profile", "/college/departments", "/college/members", "/college/audit-log"]));
  expect(links("COLLEGE_ADMIN")).not.toContain("/admin/colleges");
  expect(links("TEACHER")).toEqual(expect.arrayContaining(["/teacher/students", "/teacher/departments"]));
  expect(links("TEACHER")).not.toContain("/college/members");
  expect(links("STUDENT")).toEqual(expect.arrayContaining(["/student/dashboard", "/quizzes", "/quizResults"]));
  expect(links("STUDENT")).not.toContain("/teacher/students");
  expect(links("PARTICIPANT")).toEqual(expect.arrayContaining(["/profile", "/quizzes"]));
});

test("the shell renders the sidebar of the current role", () => {
  setSession({ memberships: [membership(1, "Alpha", "TEACHER")], activeOrganisationId: 1 });
  renderAt(<AppShell><p>content</p></AppShell>);
  const nav = within(screen.getAllByRole("navigation", { name: "Main" })[0]);
  expect(nav.getByRole("link", { name: "My students" })).toHaveAttribute("href", "/teacher/students");
  expect(nav.queryByRole("link", { name: "Members" })).not.toBeInTheDocument();
});

test("platform admin shell shows the website content link", () => {
  setSession({ roles: ["ADMIN", "USER"] });
  renderAt(<AppShell><p>content</p></AppShell>);
  const nav = within(screen.getAllByRole("navigation", { name: "Main" })[0]);
  expect(nav.getByRole("link", { name: "Website content" })).toHaveAttribute("href", "/admin/website");
});

test("My dashboard goes to the right place per role", () => {
  const cases = [
    [{ roles: ["ADMIN", "USER"] }, "/admin/dashboard"],
    [{ memberships: [membership(1, "A", "COLLEGE_ADMIN")], activeOrganisationId: 1 }, "/college/dashboard"],
    [{ memberships: [membership(1, "A", "TEACHER")], activeOrganisationId: 1 }, "/teacher/students"],
    [{ memberships: [membership(1, "A", "STUDENT")], activeOrganisationId: 1 }, "/student/dashboard"],
    [{}, "/profile"],
  ];
  cases.forEach(([session, path]) => {
    localStorage.clear();
    setSession(session);
    expect(dashboardPath(JSON.parse(localStorage.getItem("user")))).toBe(path);
  });
});

test("the avatar menu links to the role dashboard", () => {
  setSession({ memberships: [membership(1, "A", "STUDENT")], activeOrganisationId: 1 });
  renderAt(<AvatarMenu />);
  fireEvent.click(screen.getByRole("button", { name: /account menu/i }));
  expect(screen.getByRole("menuitem", { name: "My dashboard" })).toHaveAttribute("href", "/student/dashboard");
});
