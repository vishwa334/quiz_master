import React from "react";
import { screen, fireEvent, waitFor, within } from "@testing-library/react";
import MembersView from "../components/org/MembersView";
import AddMemberModal from "../components/org/AddMemberModal";
import TempPasswordModal from "../components/ui/TempPasswordModal";
import orgServices from "../services/orgServices";
import { validateDepartments, departmentRule } from "../lib/memberRules";
import { memberActions } from "../lib/stateMachines";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/orgServices");

const DEPTS = [{ id: 1, name: "Physics", status: "ACTIVE" }, { id: 2, name: "Maths", status: "ACTIVE" }];
const member = (o = {}) => ({ membershipId: 10, userId: 77, username: "sam", firstName: "Sam", lastName: "Lee", email: "sam@x.com", role: "STUDENT", status: "PENDING", registrationNo: "R1", departments: [{ id: 1, name: "Physics" }], createdAt: "2026-12-01T00:00:00Z", ...o });

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ memberships: [membership(1, "Alpha", "COLLEGE_ADMIN")], activeOrganisationId: 1 });
  orgServices.listDepartments.mockResolvedValue({ items: DEPTS, nextCursor: null });
  orgServices.listMembers.mockResolvedValue({ items: [member()], nextCursor: null });
});

test("department rules: student exactly one, teacher at least one, admin none", () => {
  expect(departmentRule("STUDENT")).toBe("ONE");
  expect(validateDepartments("STUDENT", [])).toMatch(/exactly one/);
  expect(validateDepartments("STUDENT", [1, 2])).toMatch(/exactly one/);
  expect(validateDepartments("STUDENT", [1])).toBeNull();
  expect(validateDepartments("TEACHER", [])).toMatch(/at least one/);
  expect(validateDepartments("TEACHER", [1, 2])).toBeNull();
  expect(validateDepartments("COLLEGE_ADMIN", [])).toBeNull();
});

test("member actions follow the state machine and hide self-suspension", () => {
  expect(memberActions({ status: "PENDING", userId: 5 }, 1)).toEqual(["approve", "reject"]);
  expect(memberActions({ status: "ACTIVE", userId: 5 }, 1)).toEqual(["suspend"]);
  expect(memberActions({ status: "SUSPENDED", userId: 5 }, 1)).toEqual(["reactivate"]);
  expect(memberActions({ status: "REJECTED", userId: 5 }, 1)).toEqual([]);
  expect(memberActions({ status: "ACTIVE", userId: 1 }, 1)).toEqual([]);
});

test("adding a student needs exactly one department and a registration number", async () => {
  const onCreated = jest.fn();
  renderAt(<AddMemberModal open departments={DEPTS} onClose={() => {}} onCreated={onCreated} />);
  fireEvent.change(screen.getByLabelText(/First name/), { target: { value: "Ria" } });
  fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "ria@x.com" } });
  fireEvent.click(screen.getByRole("button", { name: "Add person" }));
  expect(await screen.findByText("Choose exactly one department for a student.")).toBeInTheDocument();
  expect(screen.getByText("Registration number is required for a student.")).toBeInTheDocument();
  expect(orgServices.createMember).not.toHaveBeenCalled();

  // a student gets a single-choice control, not checkboxes
  expect(screen.queryByRole("checkbox")).not.toBeInTheDocument();
  fireEvent.change(screen.getByLabelText(/Department/), { target: { value: "2" } });
  fireEvent.change(screen.getByLabelText(/Registration number/), { target: { value: "REG-9" } });
  orgServices.createMember.mockResolvedValue({ member: member() });
  fireEvent.click(screen.getByRole("button", { name: "Add person" }));
  await waitFor(() => expect(onCreated).toHaveBeenCalled());
  expect(orgServices.createMember.mock.calls[0][0]).toMatchObject({ role: "STUDENT", departmentIds: [2], registrationNo: "REG-9" });
});

test("a teacher can pick several departments but needs at least one", async () => {
  renderAt(<AddMemberModal open departments={DEPTS} onClose={() => {}} onCreated={() => {}} />);
  fireEvent.change(screen.getByLabelText(/^Role/), { target: { value: "TEACHER" } });
  fireEvent.change(screen.getByLabelText(/First name/), { target: { value: "Tia" } });
  fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "tia@x.com" } });
  fireEvent.click(screen.getByRole("button", { name: "Add person" }));
  expect(await screen.findByText("Choose at least one department for a teacher.")).toBeInTheDocument();
  expect(screen.getAllByRole("checkbox")).toHaveLength(2);
  expect(orgServices.createMember).not.toHaveBeenCalled();
});

test("the temporary password is shown once, with a warning, and gone after closing", async () => {
  orgServices.createMember.mockResolvedValue({ member: member({ status: "ACTIVE" }), temporaryPassword: "Tmp9PassWord1234" });
  renderAt(<MembersView mode="admin" />, "/college/members");
  fireEvent.click(await screen.findByRole("button", { name: "Add person" }));
  fireEvent.change(screen.getByLabelText(/First name/), { target: { value: "Ria" } });
  fireEvent.change(screen.getByLabelText(/^Email/), { target: { value: "ria@x.com" } });
  const dialog = within(screen.getByRole("dialog"));
  await waitFor(() => expect(dialog.getByLabelText(/Department/)).toBeInTheDocument());
  fireEvent.change(dialog.getByLabelText(/Department/), { target: { value: "1" } });
  fireEvent.change(dialog.getByLabelText(/Registration number/), { target: { value: "R5" } });
  fireEvent.click(within(screen.getByRole("dialog")).getByRole("button", { name: "Add person" }));
  const shown = await screen.findByTestId("temp-password");
  expect(shown).toHaveTextContent("Tmp9PassWord1234");
  expect(screen.getByText(/shown only once/)).toBeInTheDocument();
  expect(screen.getByRole("button", { name: "Copy password" })).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "I have saved it" }));
  expect(screen.queryByTestId("temp-password")).not.toBeInTheDocument();
  expect(screen.queryByText("Tmp9PassWord1234")).not.toBeInTheDocument();
});

test("TempPasswordModal cannot be dismissed with Esc", () => {
  const onClose = jest.fn();
  renderAt(<TempPasswordModal open username="u" password="abc" onClose={onClose} />);
  fireEvent.keyDown(document, { key: "Escape" });
  expect(onClose).not.toHaveBeenCalled();
});

test("members list offers only the actions the state allows", async () => {
  renderAt(<MembersView mode="admin" />, "/college/members");
  fireEvent.click(await screen.findByRole("button", { name: "Actions for Sam Lee" }));
  expect(screen.getByRole("menuitem", { name: "Approve Sam Lee" })).toBeInTheDocument();
  expect(screen.getByRole("menuitem", { name: "Reject Sam Lee" })).toBeInTheDocument();
  expect(screen.queryByRole("menuitem", { name: "Suspend Sam Lee" })).not.toBeInTheDocument();
  expect(screen.getByRole("menuitem", { name: "Edit departments of Sam Lee" })).toBeInTheDocument();
});

test("teacher view is read-only: no add button, no actions", async () => {
  setSession({ memberships: [membership(1, "Alpha", "TEACHER")], activeOrganisationId: 1 });
  renderAt(<MembersView mode="teacher" />, "/teacher/students");
  expect(await screen.findByText("Sam Lee")).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Add person" })).not.toBeInTheDocument();
  expect(screen.queryByRole("button", { name: /Approve/ })).not.toBeInTheDocument();
  expect(orgServices.listMembers.mock.calls[0][0]).toMatchObject({ role: "STUDENT" });
});

test("Load more uses the cursor", async () => {
  orgServices.listMembers.mockResolvedValueOnce({ items: [member()], nextCursor: 9 }).mockResolvedValueOnce({ items: [member({ membershipId: 5, firstName: "Zed", lastName: "Q" })], nextCursor: null });
  renderAt(<MembersView mode="admin" />, "/college/members");
  fireEvent.click(await screen.findByRole("button", { name: "Load more" }));
  expect(await screen.findByText("Zed Q")).toBeInTheDocument();
  expect(orgServices.listMembers.mock.calls[1][0]).toMatchObject({ cursor: 9 });
});
