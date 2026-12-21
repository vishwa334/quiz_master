import React, { useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import FormField from "../../components/ui/FormField";
import FilterBar from "../../components/ui/FilterBar";
import StatusBadge from "../../components/ui/StatusBadge";
import ActionMenu from "../../components/ui/ActionMenu";
import ConfirmModal from "../../components/ui/ConfirmModal";
import PlatformRoleModal from "../../components/admin/PlatformRoleModal";
import UserDevicesModal from "../../components/security/UserDevicesModal";
import useSecurityActive from "../../lib/useSecurityActive";
import adminServices from "../../services/adminServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useSession from "../../lib/useSession";
import { fmtDate } from "../../lib/format";
import usePageMeta from "../../lib/usePageMeta";

const AdminUsersPage = () => {
  usePageMeta("Users");
  const { user: me } = useSession();
  const [search, setSearch] = useState("");
  const [status, setStatus] = useState("");
  const q = useDebounced(search);
  const list = useCursorList(adminServices.listUsers, { q, status });
  const [pending, setPending] = useState(null); // { user, action }
  const [busy, setBusy] = useState(false);
  const [roleUser, setRoleUser] = useState(null);
  const [devicesUser, setDevicesUser] = useState(null);
  const securityOn = useSecurityActive();

  const run = async () => {
    setBusy(true);
    try {
      const updated = pending.action === "suspend" ? await adminServices.suspendUser(pending.user.userId) : await adminServices.reactivateUser(pending.user.userId);
      list.replace(updated, (u) => u.userId);
      toast.success(`${updated.username} ${pending.action === "suspend" ? "suspended" : "reactivated"}`, { position: "top-center" });
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setPending(null);
      setBusy(false);
    }
  };

  const columns = [
    { key: "name", header: "Name", render: (u) => [u.firstName, u.lastName].filter(Boolean).join(" ") || "-" },
    { key: "username", header: "Username" },
    { key: "email", header: "Email", render: (u) => u.email || "-" },
    { key: "roles", header: "Platform role", render: (u) => (u.roles || []).join(", ") || "-" },
    { key: "status", header: "Status", render: (u) => <StatusBadge status={u.active ? "ACTIVE" : "SUSPENDED"} /> },
    { key: "createdAt", header: "Joined", render: (u) => fmtDate(u.createdAt) },
    {
      key: "actions", header: "Actions",
      render: (u) => {
        if (me && u.userId === me.userId) return <span className="text-sm text-qm-muted-text">You</span>;
        const action = u.active ? "suspend" : "reactivate";
        return (
          <ActionMenu
            label={`Actions for ${u.username}`}
            actions={[
              { key: action, label: u.active ? "Suspend" : "Reactivate", danger: u.active, ariaLabel: `${u.active ? "Suspend" : "Reactivate"} ${u.username}`, onClick: () => setPending({ user: u, action }) },
              { key: "roles", label: "Change platform role", ariaLabel: `Change platform role of ${u.username}`, onClick: () => setRoleUser(u) },
              ...(securityOn ? [{ key: "devices", label: "View devices", ariaLabel: `View devices of ${u.username}`, onClick: () => setDevicesUser(u) }] : []),
            ]}
          />
        );
      },
    },
  ];

  return (
    <div>
      <PageHeader title="Users" subtitle="Every account on the platform." />
      <FilterBar label="Filter users">
        <FormField className="!mb-0 w-64" label="Search name, username or email" type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All</option>
          <option value="ACTIVE">Active</option>
          <option value="SUSPENDED">Suspended</option>
        </FormField>
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="admin-users" caption="Users" columns={columns} items={list.items} getKey={(u) => u.userId} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No users found" emptyText="Try a different search." />
      {securityOn && <UserDevicesModal user={devicesUser} onClose={() => setDevicesUser(null)} />}
      <PlatformRoleModal
        user={roleUser}
        onClose={() => setRoleUser(null)}
        onSaved={(updated) => {
          list.replace(updated, (u) => u.userId);
          toast.success(`${updated.username} is now ${(updated.roles || []).includes("ADMIN") ? "a platform administrator" : "a regular member"}`, { position: "top-center" });
          setRoleUser(null);
        }}
      />
      <ConfirmModal
        open={!!pending}
        title={pending && pending.action === "suspend" ? `Suspend ${pending.user.username}?` : `Reactivate ${pending ? pending.user.username : ""}?`}
        message={pending && pending.action === "suspend" ? "This person can no longer sign in anywhere until you reactivate them." : "This person can sign in again."}
        confirmLabel={pending && pending.action === "suspend" ? "Suspend" : "Reactivate"}
        danger={!!pending && pending.action === "suspend"}
        loading={busy}
        onConfirm={run}
        onCancel={() => setPending(null)}
      />
    </div>
  );
};
export default AdminUsersPage;
