import React, { useState } from "react";
import { useSearchParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../ui/PageHeader";
import Button from "../ui/Button";
import DataTable from "../ui/DataTable";
import FormField from "../ui/FormField";
import FilterBar from "../ui/FilterBar";
import StatusBadge from "../ui/StatusBadge";
import ActionMenu from "../ui/ActionMenu";
import ConfirmModal from "../ui/ConfirmModal";
import TempPasswordModal from "../ui/TempPasswordModal";
import AddMemberModal from "./AddMemberModal";
import EditDepartmentsModal from "./EditDepartmentsModal";
import orgServices from "../../services/orgServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useSession from "../../lib/useSession";
import useDepartmentOptions from "../../lib/useDepartmentOptions";
import { ACTION_LABELS, memberActions } from "../../lib/stateMachines";
import { ROLE_OPTIONS } from "../../lib/memberRules";
import { ROLE_LABELS } from "../../lib/session";
import { fmtDate } from "../../lib/format";

const SERVICE = { approve: "approveMember", reject: "rejectMember", suspend: "suspendMember", reactivate: "reactivateMember" };
const DONE = { approve: "approved", reject: "rejected", suspend: "suspended", reactivate: "reactivated" };
const CONFIRM_TEXT = {
  approve: "The person becomes an active member and can use the college.",
  reject: "The request is closed and the person does not join the college.",
  suspend: "The person loses access to this college until you reactivate them.",
  reactivate: "The person gets access to this college again.",
};

/**
 * Members of the college. mode "admin": all filters, add, state actions, edit departments.
 * mode "teacher": read-only list of students in the teacher's own departments (the server limits it).
 */
const MembersView = ({ mode = "admin" }) => {
  const admin = mode === "admin";
  const { user } = useSession();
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
  const [pending, setPending] = useState(null); // { member, action }
  const [busy, setBusy] = useState(false);
  const [secret, setSecret] = useState(null); // { username, password } - only while the modal is open

  const name = (m) => [m.firstName, m.lastName].filter(Boolean).join(" ") || m.username;

  const runAction = async () => {
    setBusy(true);
    try {
      const updated = await orgServices[SERVICE[pending.action]](pending.member.membershipId);
      list.replace(updated, (m) => m.membershipId);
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
            if (m.role !== "COLLEGE_ADMIN") actions.push({ key: "dept", label: "Edit departments", ariaLabel: `Edit departments of ${name(m)}`, onClick: () => setEditing(m) });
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
        actions={admin && <Button onClick={() => setAdding(true)}>Add person</Button>}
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
        </FormField>
        <FormField as="select" className="!mb-0" label="Department" value={departmentId} onChange={(e) => setDepartmentId(e.target.value)}>
          <option value="">All departments</option>
          {departments.map((d) => <option key={d.id} value={d.id}>{d.name}</option>)}
        </FormField>
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <DataTable
        caption={admin ? "Members" : "My students"}
        columns={columns}
        rows={list.items}
        getRowId={(m) => m.membershipId}
        loading={list.loading}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle={admin ? "No members found" : "No students found"}
        emptyText={admin ? "Add a person, or share a department join code so people can request to join." : "Students appear here once they join your departments."}
      />
      {admin && (
        <>
          <AddMemberModal open={adding} departments={departments} onClose={() => setAdding(false)} onCreated={created} />
          <EditDepartmentsModal member={editing} departments={departments} onClose={() => setEditing(null)} onSaved={(m) => { list.replace(m, (x) => x.membershipId); setEditing(null); }} />
          <ConfirmModal
            open={!!pending}
            title={pending ? `${ACTION_LABELS[pending.action]} ${name(pending.member)}?` : ""}
            message={pending ? CONFIRM_TEXT[pending.action] : ""}
            confirmLabel={pending ? ACTION_LABELS[pending.action] : "Confirm"}
            danger={!!pending && (pending.action === "reject" || pending.action === "suspend")}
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
