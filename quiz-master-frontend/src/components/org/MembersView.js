import React, { useEffect, useMemo, useState } from "react";
import { useNavigate, useSearchParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../ui/PageHeader";
import Button from "../ui/Button";
import CollectionView from "../ui/CollectionView";
import FormField from "../ui/FormField";
import FilterBar from "../ui/FilterBar";
import StatusBadge from "../ui/StatusBadge";
import ActionMenu from "../ui/ActionMenu";
import ConfirmModal from "../ui/ConfirmModal";
import ReasonModal from "../ui/ReasonModal";
import BulkResultModal from "./BulkResultModal";
import TempPasswordModal from "../ui/TempPasswordModal";
import AddMemberModal from "./AddMemberModal";
import EditDepartmentsModal from "./EditDepartmentsModal";
import EditMemberModal from "./EditMemberModal";
import orgServices from "../../services/orgServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useSession from "../../lib/useSession";
import useDepartmentOptions from "../../lib/useDepartmentOptions";
import { ACTION_LABELS, memberActions, canRemoveMember, canEditMember } from "../../lib/stateMachines";
import { ROLE_OPTIONS } from "../../lib/memberRules";
import { ROLE_LABELS } from "../../lib/session";
import { fmtDate } from "../../lib/format";

const SERVICE = { approve: "approveMember", reject: "rejectMember", suspend: "suspendMember", reactivate: "reactivateMember", remove: "removeMember" };
const BULK_MAX = 200;
const DONE = { approve: "approved", reject: "rejected", suspend: "suspended", reactivate: "reactivated", remove: "removed" };
const CONFIRM_TEXT = {
  approve: "The person becomes an active member and can use the college.",
  reject: "The request is closed and the person does not join the college.",
  suspend: "The person loses access to this college until you reactivate them.",
  reactivate: "The person gets access to this college again.",
  remove: "Their past results and history are kept; they lose access to this college.",
};

/**
 * Members of the college. mode "admin": all filters, add, state actions, edit departments.
 * mode "teacher": read-only list of students in the teacher's own departments (the server limits it).
 */
const MembersView = ({ mode = "admin" }) => {
  const admin = mode === "admin";
  const { user } = useSession();
  const navigate = useNavigate();
  const [search, setSearch] = useState("");
  const [role, setRole] = useState("");
  const [searchParams] = useSearchParams();
  const [status, setStatus] = useState(searchParams.get("status") || "");
  const [departmentId, setDepartmentId] = useState("");
  const q = useDebounced(search);
  const { departments } = useDepartmentOptions();
  const list = useCursorList(orgServices.listMembers, { q, role: admin ? role : "STUDENT", status, departmentId });
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState(null);
  const [editingDetails, setEditingDetails] = useState(null);
  const [pending, setPending] = useState(null); // { member, action }
  const [busy, setBusy] = useState(false);
  const [secret, setSecret] = useState(null); // { username, password } - only while the modal is open

  const [selected, setSelected] = useState(() => new Set());
  const [bulkAction, setBulkAction] = useState(null); // "approve" | "reject" | "suspend" | "reactivate"
  const [bulkBusy, setBulkBusy] = useState(false);
  const [bulkResult, setBulkResult] = useState(null);

  useEffect(() => setSelected(new Set()), [q, role, status, departmentId]);
  const byId = useMemo(() => new Map(list.items.map((m) => [m.membershipId, m])), [list.items]);
  const allOnPage = list.items.length > 0 && list.items.every((m) => selected.has(m.membershipId));
  const toggleOne = (id) => setSelected((old) => { const n = new Set(old); if (n.has(id)) n.delete(id); else n.add(id); return n; });
  const toggleAll = () => setSelected(allOnPage ? new Set() : new Set(list.items.map((m) => m.membershipId)));
  const tooMany = selected.size > BULK_MAX;

  const runBulk = async (reason) => {
    setBulkBusy(true);
    try {
      const res = await orgServices.bulkMembers(bulkAction.toUpperCase(), Array.from(selected), reason);
      setBulkResult({ ...res, label: ACTION_LABELS[bulkAction] });
      setSelected(new Set());
      list.reload();
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setBulkAction(null);
      setBulkBusy(false);
    }
  };

  const name = (m) => [m.firstName, m.lastName].filter(Boolean).join(" ") || m.username;

  const runAction = async () => {
    setBusy(true);
    try {
      const updated = await orgServices[SERVICE[pending.action]](pending.member.membershipId);
      // A removed member leaves the list (unless the Removed filter is on).
      if (pending.action === "remove" && status !== "REMOVED") list.reload();
      else list.replace(updated, (m) => m.membershipId);
      toast.success(`${name(pending.member)} ${DONE[pending.action]}`, { position: "top-center" });
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setPending(null);
      setBusy(false);
    }
  };

  const created = (res) => {
    setAdding(false);
    list.reload();
    if (res.temporaryPassword) setSecret({ username: res.member && res.member.username, password: res.temporaryPassword });
    else toast.success("Added. The existing account joined this college.", { position: "top-center" });
  };

  const columns = [
    ...(admin
      ? [{
          key: "select",
          header: <input type="checkbox" aria-label="Select all people on this page" checked={allOnPage} disabled={list.items.length === 0} onChange={toggleAll} className="h-4 w-4" />,
          render: (m) => <input type="checkbox" aria-label={`Select ${name(m)}`} checked={selected.has(m.membershipId)} onChange={() => toggleOne(m.membershipId)} className="h-4 w-4" />,
        }]
      : []),
    { key: "name", header: "Name", render: (m) => <span><span className="font-semibold">{name(m)}</span><span className="block text-sm text-qm-muted-text">{m.email}</span></span> },
    ...(admin ? [{ key: "role", header: "Role", render: (m) => ROLE_LABELS[m.role] || m.role }] : []),
    { key: "reg", header: "Reg. no.", render: (m) => m.registrationNo || "-" },
    { key: "departments", header: "Departments", render: (m) => (m.departments || []).map((d) => d.name).join(", ") || "-" },
    { key: "status", header: "Status", render: (m) => <StatusBadge status={m.status} /> },
    { key: "createdAt", header: "Added", render: (m) => fmtDate(m.createdAt) },
    ...(admin
      ? [{
          key: "actions", header: "Actions",
          render: (m) => {
            const actions = memberActions(m, user && user.userId).map((a) => ({
              key: a, label: ACTION_LABELS[a], danger: a === "reject" || a === "suspend", ariaLabel: `${ACTION_LABELS[a]} ${name(m)}`, onClick: () => setPending({ member: m, action: a }),
            }));
            if (canEditMember(m)) actions.unshift({ key: "edit", label: "Edit details", ariaLabel: `Edit details of ${name(m)}`, onClick: () => setEditingDetails(m) });
            if (m.role !== "COLLEGE_ADMIN" && m.status !== "REMOVED") actions.push({ key: "dept", label: "Edit departments", ariaLabel: `Edit departments of ${name(m)}`, onClick: () => setEditing(m) });
            if (m.role === "STUDENT" && m.userId && m.status !== "REMOVED") actions.push({ key: "results", label: "View results", ariaLabel: `View results of ${name(m)}`, onClick: () => navigate(`/manage/students/${m.userId}/results`) });
            if (canRemoveMember(m, user && user.userId)) actions.push({ key: "remove", label: ACTION_LABELS.remove, danger: true, ariaLabel: `${ACTION_LABELS.remove} ${name(m)}`, onClick: () => setPending({ member: m, action: "remove" }) });
            return <ActionMenu label={`Actions for ${name(m)}`} actions={actions} />;
          },
        }]
      : []),
  ];

  return (
    <div>
      <PageHeader
        title={admin ? "Members" : "My students"}
        subtitle={admin ? "Teachers, students and college admins of your college." : "Students in your departments."}
        actions={admin && (
          <>
            <Button variant="secondary" to="/college/imports/new">Import from CSV</Button>
            <Button onClick={() => setAdding(true)}>Add person</Button>
          </>
        )}
      />
      <FilterBar label="Filter members">
        <FormField className="!mb-0 w-60" label="Search name, email or reg. no." type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
        {admin && (
          <FormField as="select" className="!mb-0" label="Role" value={role} onChange={(e) => setRole(e.target.value)}>
            <option value="">All roles</option>
            {ROLE_OPTIONS.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
          </FormField>
        )}
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          <option value="ACTIVE">Active</option>
          <option value="PENDING">Pending approval</option>
          <option value="SUSPENDED">Suspended</option>
          <option value="REJECTED">Rejected</option>
          <option value="REMOVED">Removed</option>
        </FormField>
        <FormField as="select" className="!mb-0" label="Department" value={departmentId} onChange={(e) => setDepartmentId(e.target.value)}>
          <option value="">All departments</option>
          {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
        </FormField>
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey={admin ? "members" : "teacher-students"}
        caption={admin ? "Members" : "My students"}
        columns={columns}
        items={list.items}
        getKey={(m) => m.membershipId}
        loading={list.loading}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle={admin ? "No members found" : "No students found"}
        emptyText={admin ? "Add a person, or share a department join code so people can request to join." : "Students appear here once they join your departments."}
      />
      {admin && selected.size > 0 && (
        <div role="region" aria-label="Bulk actions" className="sticky bottom-0 z-20 mt-qm-4 flex flex-wrap items-center gap-qm-2 rounded-qm border border-qm-primary bg-qm-surface p-qm-3 shadow-qm-md">
          <span className="font-semibold" aria-live="polite">{selected.size} selected</span>
          {["approve", "reject", "suspend", "reactivate", "remove"].map((a) => (
            <Button key={a} size="sm" variant={a === "reject" || a === "suspend" || a === "remove" ? "secondary" : "primary"} disabled={tooMany} onClick={() => setBulkAction(a)}>{ACTION_LABELS[a]}</Button>
          ))}
          <Button size="sm" variant="ghost" onClick={() => setSelected(new Set())}>Clear selection</Button>
          {tooMany && <span role="alert" className="text-sm font-semibold text-qm-danger">Select at most {BULK_MAX} people at a time.</span>}
        </div>
      )}
      {admin && (
        <>
          <ConfirmModal
            open={bulkAction === "approve" || bulkAction === "reactivate" || bulkAction === "remove"}
            title={bulkAction ? `${ACTION_LABELS[bulkAction]} ${selected.size} ${selected.size === 1 ? "person" : "people"}?` : ""}
            message={bulkAction ? CONFIRM_TEXT[bulkAction] : ""}
            confirmLabel={bulkAction ? ACTION_LABELS[bulkAction] : "Confirm"}
            danger={bulkAction === "remove"}
            loading={bulkBusy}
            onConfirm={() => runBulk("")}
            onCancel={() => setBulkAction(null)}
          />
          <ReasonModal
            open={bulkAction === "reject" || bulkAction === "suspend"}
            title={bulkAction ? `${ACTION_LABELS[bulkAction]} ${selected.size} ${selected.size === 1 ? "person" : "people"}?` : ""}
            message={bulkAction ? CONFIRM_TEXT[bulkAction] : ""}
            confirmLabel={bulkAction ? ACTION_LABELS[bulkAction] : "Confirm"}
            loading={bulkBusy}
            onConfirm={runBulk}
            onCancel={() => setBulkAction(null)}
          />
          <BulkResultModal result={bulkResult} nameOf={(id) => (byId.get(id) ? name(byId.get(id)) : `Member ${id}`)} onClose={() => setBulkResult(null)} />
          <AddMemberModal open={adding} departments={departments} onClose={() => setAdding(false)} onCreated={created} />
          <EditDepartmentsModal member={editing} departments={departments} onClose={() => setEditing(null)} onSaved={(m) => { list.replace(m, (x) => x.membershipId); setEditing(null); }} />
          <EditMemberModal member={editingDetails} onClose={() => setEditingDetails(null)} onSaved={(m) => { list.replace(m, (x) => x.membershipId); setEditingDetails(null); }} />
          <ConfirmModal
            open={!!pending}
            title={pending ? `${ACTION_LABELS[pending.action]} ${name(pending.member)}?` : ""}
            message={pending ? CONFIRM_TEXT[pending.action] : ""}
            confirmLabel={pending ? ACTION_LABELS[pending.action] : "Confirm"}
            danger={!!pending && (pending.action === "reject" || pending.action === "suspend" || pending.action === "remove")}
            loading={busy}
            onConfirm={runAction}
            onCancel={() => setPending(null)}
          />
          <TempPasswordModal open={!!secret} username={secret && secret.username} password={secret ? secret.password : ""} onClose={() => setSecret(null)} />
        </>
      )}
    </div>
  );
};
export default MembersView;
