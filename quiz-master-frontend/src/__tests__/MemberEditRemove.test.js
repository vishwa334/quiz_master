import React from "react";
import { screen, fireEvent, waitFor, within } from "@testing-library/react";
import MembersView from "../components/org/MembersView";
import EditMemberModal from "../components/org/EditMemberModal";
import orgServices from "../services/orgServices";
import { memberActions, canRemoveMember, canEditMember } from "../lib/stateMachines";
import { renderAt, setSession, membership } from "../testUtils";

jest.mock("../services/orgServices");

const member = (o = {}) => ({ membershipId: 10, userId: 77, username: "sam", firstName: "Sam", lastName: "Lee", email: "sam@x.com", role: "STUDENT", status: "ACTIVE", registrationNo: "R1", departments: [{ id: 1, name: "Physics" }], createdAt: "2026-12-01T00:00:00Z", ...o });
const detail = (o = {}, locked = []) => ({ member: member(o), phone: "0123", lockedFields: locked });

beforeEach(() => {
  localStorage.clear();
  jest.resetAllMocks();
  setSession({ memberships: [membership(1, "Alpha", "COLLEGE_ADMIN")], activeOrganisationId: 1 });
  orgServices.listDepartments.mockResolvedValue({ items: [], nextCursor: null });
  orgServices.listMembers.mockResolvedValue({ items: [member()], nextCursor: null });
});

test("remove and edit follow the state machine: REMOVED is terminal, never your own membership", () => {
  expect(canRemoveMember({ status: "PENDING", userId: 5 }, 1)).toBe(true);
  expect(canRemoveMember({ status: "ACTIVE", userId: 5 }, 1)).toBe(true);
  expect(canRemoveMember({ status: "SUSPENDED", userId: 5 }, 1)).toBe(true);
  expect(canRemoveMember({ status: "REJECTED", userId: 5 }, 1)).toBe(false);
  expect(canRemoveMember({ status: "REMOVED", userId: 5 }, 1)).toBe(false);
  expect(canRemoveMember({ status: "ACTIVE", userId: 1 }, 1)).toBe(false);
  expect(memberActions({ status: "REMOVED", userId: 5 }, 1)).toEqual([]);
  expect(canEditMember({ status: "REMOVED" })).toBe(false);
  expect(canEditMember({ status: "ACTIVE" })).toBe(true);
});

test("edit details: loads the member, saves and shows server field errors", async () => {
  orgServices.getMember.mockResolvedValue(detail());
  orgServices.updateMember.mockRejectedValueOnce(Object.assign(new Error("x"), { api: { status: 409, code: "EMAIL_TAKEN", message: "Email is already registered", fields: {}, data: { email: "is already registered" } } }));
  orgServices.updateMember.mockResolvedValueOnce(detail({ firstName: "Samuel" }));
  const onSaved = jest.fn();
  renderAt(<EditMemberModal member={member()} onClose={() => {}} onSaved={onSaved} />);
  const first = await screen.findByLabelText(/First name/);
  expect(first).toHaveValue("Sam");
  expect(screen.getByLabelText(/Phone/)).toHaveValue("0123");
  expect(screen.queryByRole("note")).not.toBeInTheDocument();
  fireEvent.change(first, { target: { value: "Samuel" } });
  fireEvent.click(screen.getByRole("button", { name: "Save details" }));
  expect(await screen.findByText("is already registered")).toBeInTheDocument();
  fireEvent.click(screen.getByRole("button", { name: "Save details" }));
  await waitFor(() => expect(onSaved).toHaveBeenCalled());
  expect(orgServices.updateMember).toHaveBeenLastCalledWith(10, { firstName: "Samuel", lastName: "Lee", email: "sam@x.com", phone: "0123", registrationNo: "R1" });
});

test("edit details: locked fields are read-only with a notice, registration number stays editable and required", async () => {
  orgServices.getMember.mockResolvedValue(detail({}, ["firstName", "lastName", "email", "phone"]));
  renderAt(<EditMemberModal member={member()} onClose={() => {}} onSaved={() => {}} />);
  expect(await screen.findByRole("note")).toHaveTextContent(/cannot be changed here/);
  expect(screen.getByLabelText(/First name/)).toBeDisabled();
  expect(screen.getByLabelText(/^Email/)).toBeDisabled();
  expect(screen.getByLabelText(/Phone/)).toBeDisabled();
  const reg = screen.getByLabelText(/Registration number/);
  expect(reg).not.toBeDisabled();
  fireEvent.change(reg, { target: { value: " " } });
  fireEvent.click(screen.getByRole("button", { name: "Save details" }));
  expect(await screen.findByText("Registration number is required for a student.")).toBeInTheDocument();
  expect(orgServices.updateMember).not.toHaveBeenCalled();
});

test("members row: Edit details opens the modal from the Actions menu", async () => {
  orgServices.getMember.mockResolvedValue(detail());
  renderAt(<MembersView mode="admin" />, "/college/members");
  await screen.findByText("Sam Lee");
  fireEvent.click(screen.getByRole("button", { name: "Actions for Sam Lee" }));
  fireEvent.click(screen.getByRole("menuitem", { name: "Edit details of Sam Lee" }));
  expect(await screen.findByRole("form", { name: "Edit details" })).toBeInTheDocument();
  expect(orgServices.getMember).toHaveBeenCalledWith(10);
});

test("remove from college asks first, explains history is kept, then removes and refreshes the list", async () => {
  orgServices.removeMember.mockResolvedValue(member({ status: "REMOVED" }));
  renderAt(<MembersView mode="admin" />, "/college/members");
  await screen.findByText("Sam Lee");
  fireEvent.click(screen.getByRole("button", { name: "Actions for Sam Lee" }));
  fireEvent.click(screen.getByRole("menuitem", { name: "Remove from college Sam Lee" }));
  const dialog = within(screen.getByRole("dialog"));
  expect(dialog.getByText("Their past results and history are kept; they lose access to this college.")).toBeInTheDocument();
  expect(orgServices.removeMember).not.toHaveBeenCalled();
  fireEvent.click(dialog.getByRole("button", { name: "Remove from college" }));
  await waitFor(() => expect(orgServices.removeMember).toHaveBeenCalledWith(10));
  await waitFor(() => expect(orgServices.listMembers.mock.calls.length).toBeGreaterThan(1)); // reloaded: removed members are hidden
});

test("a removed member has no Edit, Remove or state actions; the Removed filter exists", async () => {
  orgServices.listMembers.mockResolvedValue({ items: [member({ status: "REMOVED" })], nextCursor: null });
  renderAt(<MembersView mode="admin" />, "/college/members?status=REMOVED");
  await screen.findByText("Sam Lee");
  expect(screen.getByRole("option", { name: "Removed" })).toBeInTheDocument();
  expect(screen.queryByRole("button", { name: "Actions for Sam Lee" })).not.toBeInTheDocument();
  expect(orgServices.listMembers.mock.calls[0][0]).toMatchObject({ status: "REMOVED" });
});

test("bulk remove: confirm first, then one REMOVE call and a result summary", async () => {
  const m = (id, first) => member({ membershipId: id, userId: 100 + id, firstName: first, lastName: "X", username: first.toLowerCase() });
  orgServices.listMembers.mockResolvedValue({ items: [m(1, "Ann"), m(2, "Bob")], nextCursor: null });
  orgServices.bulkMembers.mockResolvedValue({ results: [{ membershipId: 1, ok: true }, { membershipId: 2, ok: false, errorCode: "LAST_ADMIN", message: "x" }], okCount: 1, failedCount: 1 });
  renderAt(<MembersView mode="admin" />, "/college/members");
  await screen.findByText("Ann X");
  fireEvent.click(screen.getByLabelText("Select all people on this page"));
  fireEvent.click(within(screen.getByRole("region", { name: "Bulk actions" })).getByRole("button", { name: "Remove from college" }));
  const dialog = within(screen.getByRole("dialog"));
  expect(dialog.getByText(/past results and history are kept/)).toBeInTheDocument();
  expect(orgServices.bulkMembers).not.toHaveBeenCalled();
  fireEvent.click(dialog.getByRole("button", { name: "Remove from college" }));
  expect(await screen.findByText("1 of 2 people were changed.")).toBeInTheDocument();
  expect(orgServices.bulkMembers).toHaveBeenCalledWith("REMOVE", [1, 2], "");
});
