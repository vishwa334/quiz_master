import React, { useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../ui/PageHeader";
import Button from "../ui/Button";
import CollectionView from "../ui/CollectionView";
import FormField from "../ui/FormField";
import StatusBadge from "../ui/StatusBadge";
import ActionMenu from "../ui/ActionMenu";
import ConfirmModal from "../ui/ConfirmModal";
import CopyButton from "../ui/CopyButton";
import Modal from "../ui/Modal";
import Card from "../ui/Card";
import orgServices from "../../services/orgServices";
import useCursorList from "../../lib/useCursorList";
import { fmtDate } from "../../lib/format";

/**
 * Departments. mode "admin": create, rename, archive, join code with copy and regenerate.
 * mode "teacher": the teacher's own departments, read-only (the server sends no join codes to them).
 */
const DepartmentsView = ({ mode = "admin" }) => {
  const admin = mode === "admin";
  const list = useCursorList(orgServices.listDepartments, {});
  const [newName, setNewName] = useState("");
  const [createError, setCreateError] = useState(null);
  const [creating, setCreating] = useState(false);
  const [renaming, setRenaming] = useState(null);
  const [renameValue, setRenameValue] = useState("");
  const [renameError, setRenameError] = useState(null);
  const [pending, setPending] = useState(null); // { dept, action: "archive"|"regenerate" }
  const [busy, setBusy] = useState(false);

  const create = async (e) => {
    e.preventDefault();
    if (!newName.trim()) return setCreateError("Enter a department name.");
    setCreating(true);
    setCreateError(null);
    try {
      const d = await orgServices.createDepartment(newName.trim());
      list.setItems((old) => [d, ...old]);
      setNewName("");
      toast.success(`Department "${d.name}" created`, { position: "top-center" });
    } catch (err) {
      setCreateError((err.api && (err.api.fields.name || err.api.message)) || "Could not create the department.");
    } finally {
      setCreating(false);
    }
  };

  const rename = async () => {
    if (!renameValue.trim()) return setRenameError("Enter a department name.");
    setBusy(true);
    try {
      const d = await orgServices.renameDepartment(renaming.id, renameValue.trim());
      list.replace(d, (x) => x.id);
      setRenaming(null);
      toast.success("Department renamed", { position: "top-center" });
    } catch (err) {
      setRenameError((err.api && (err.api.fields.name || err.api.message)) || "Could not rename.");
    } finally {
      setBusy(false);
    }
  };

  const confirmPending = async () => {
    setBusy(true);
    try {
      const d = pending.action === "archive" ? await orgServices.archiveDepartment(pending.dept.id) : await orgServices.regenerateCode(pending.dept.id);
      list.replace(d, (x) => x.id);
      toast.success(pending.action === "archive" ? "Department archived" : "New join code created. The old code no longer works.", { position: "top-center" });
    } catch (err) {
      toast.error((err.api && err.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setPending(null);
      setBusy(false);
    }
  };

  const columns = [
    { key: "name", header: "Department", render: (d) => <span className="font-semibold">{d.name}</span> },
    { key: "status", header: "Status", render: (d) => <StatusBadge status={d.status} /> },
    ...(admin
      ? [{
          key: "joinCode", header: "Join code",
          render: (d) =>
            d.status === "ARCHIVED" || !d.joinCode ? "-" : (
              <span className="inline-flex flex-wrap items-center gap-qm-2">
                <code className="rounded-qm bg-slate-100 px-2 py-1 font-mono">{d.joinCode}</code>
                <CopyButton value={d.joinCode} label="Copy" aria-label={`Copy join code of ${d.name}`} />
              </span>
            ),
        }]
      : []),
    { key: "createdAt", header: "Created", render: (d) => fmtDate(d.createdAt) },
    ...(admin
      ? [{
          key: "actions", header: "Actions",
          render: (d) =>
            d.status === "ARCHIVED" ? "-" : (
              <ActionMenu
                label={`Actions for ${d.name}`}
                actions={[
                  { key: "rename", label: "Rename", ariaLabel: `Rename ${d.name}`, onClick: () => { setRenaming(d); setRenameValue(d.name); setRenameError(null); } },
                  { key: "regen", label: "New join code", ariaLabel: `Regenerate join code of ${d.name}`, onClick: () => setPending({ dept: d, action: "regenerate" }) },
                  { key: "archive", label: "Archive", danger: true, ariaLabel: `Archive ${d.name}`, onClick: () => setPending({ dept: d, action: "archive" }) },
                ]}
              />
            ),
        }]
      : []),
  ];

  return (
    <div>
      <PageHeader title={admin ? "Departments" : "My departments"} subtitle={admin ? "People join a college through a department. Share its join code so they can request to join." : "Departments you teach in."} />
      {admin && (
        <Card className="mb-qm-6">
          <form onSubmit={create} className="flex flex-wrap items-end gap-qm-3" aria-label="Create department">
            <FormField className="!mb-0 w-72" label="New department name" maxLength={200} value={newName} onChange={(e) => setNewName(e.target.value)} error={createError} />
            <Button type="submit" loading={creating}>Create department</Button>
          </form>
        </Card>
      )}
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey={admin ? "departments" : "teacher-departments"} caption="Departments" columns={columns} items={list.items} getKey={(d) => d.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle={admin ? "No departments yet" : "You are not in any department yet"} emptyText={admin ? "Create your first department above." : "Ask your college admin to add you to a department."} />
      {admin && (
        <>
          <Modal open={!!renaming} title="Rename department" onClose={() => setRenaming(null)} labelledBy="qm-rename-title" footer={<><Button variant="ghost" onClick={() => setRenaming(null)}>Cancel</Button><Button loading={busy} onClick={rename}>Save name</Button></>}>
            <FormField label="Department name" maxLength={200} value={renameValue} onChange={(e) => setRenameValue(e.target.value)} error={renameError} />
          </Modal>
          <ConfirmModal
            open={!!pending}
            title={pending ? (pending.action === "archive" ? `Archive ${pending.dept.name}?` : `New join code for ${pending.dept.name}?`) : ""}
            message={pending ? (pending.action === "archive" ? "Its join code stops working. Existing members keep their records." : "The old join code stops working immediately. Anyone holding it can no longer join.") : ""}
            confirmLabel={pending && pending.action === "archive" ? "Archive" : "Create new code"}
            danger={!!pending && pending.action === "archive"}
            loading={busy}
            onConfirm={confirmPending}
            onCancel={() => setPending(null)}
          />
        </>
      )}
    </div>
  );
};
export default DepartmentsView;
