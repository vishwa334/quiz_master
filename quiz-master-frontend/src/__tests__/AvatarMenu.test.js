import React from "react";
import { screen, fireEvent } from "@testing-library/react";
import AvatarMenu from "../components/ui/AvatarMenu";
import { renderAt, setSession, membership } from "../testUtils";

beforeEach(() => localStorage.clear());

const open = () => fireEvent.click(screen.getByRole("button", { name: /account menu/i }));

test("shows name, role badge and the account links", () => {
  setSession({ memberships: [membership(1, "Alpha College", "TEACHER")], activeOrganisationId: 1 });
  renderAt(<AvatarMenu />);
  open();
  expect(screen.getAllByText("Asha Rao").length).toBeGreaterThan(0);
  expect(screen.getAllByText("Teacher").length).toBeGreaterThan(0);
  expect(screen.getByRole("menuitem", { name: "My dashboard" })).toHaveAttribute("href", "/teacher/students");
  expect(screen.getByRole("menuitem", { name: "Change password" })).toHaveAttribute("href", "/change-password");
  expect(screen.getByRole("menuitem", { name: "Logout" })).toBeInTheDocument();
});

test("platform admin sees the admin badge and dashboard link", () => {
  setSession({ roles: ["ADMIN", "USER"] });
  renderAt(<AvatarMenu />);
  open();
  expect(screen.getAllByText("Platform admin").length).toBeGreaterThan(0);
  expect(screen.getByRole("menuitem", { name: "My dashboard" })).toHaveAttribute("href", "/admin/dashboard");
});

test("college switcher is hidden with one college and shown with two", () => {
  setSession({ memberships: [membership(1, "Alpha College")], activeOrganisationId: 1 });
  const { unmount } = renderAt(<AvatarMenu />);
  open();
  expect(screen.queryByText("Switch college")).not.toBeInTheDocument();
  unmount();

  setSession({ memberships: [membership(1, "Alpha College"), membership(2, "Beta College", "STUDENT")], activeOrganisationId: 1 });
  renderAt(<AvatarMenu />);
  open();
  expect(screen.getByText("Switch college")).toBeInTheDocument();
  expect(screen.getByRole("menuitemradio", { name: /Beta College/ })).toBeInTheDocument();
});

test("Escape closes the menu", () => {
  setSession();
  renderAt(<AvatarMenu />);
  open();
  expect(screen.getByRole("menu")).toBeInTheDocument();
  fireEvent.keyDown(screen.getByRole("menu"), { key: "Escape" });
  expect(screen.queryByRole("menu")).not.toBeInTheDocument();
});

test("logout clears the stored session", () => {
  setSession();
  renderAt(<AvatarMenu />);
  open();
  fireEvent.click(screen.getByRole("menuitem", { name: "Logout" }));
  expect(localStorage.getItem("jwtToken")).toBeNull();
  expect(localStorage.getItem("user")).toBeNull();
});
