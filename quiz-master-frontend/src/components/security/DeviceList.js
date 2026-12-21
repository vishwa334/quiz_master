import React, { useState } from "react";
import { toast } from "react-toastify";
import CollectionView from "../ui/CollectionView";
import StatusBadge from "../ui/StatusBadge";
import ActionMenu from "../ui/ActionMenu";
import ConfirmModal from "../ui/ConfirmModal";
import useCursorList from "../../lib/useCursorList";
import { fmtDateTime } from "../../lib/format";

const REVOKED_BY = {
  USER: "By the owner", LOGOUT: "Signed out", ADMIN: "By an administrator", SYSTEM_PASSWORD_CHANGE: "Password changed",
  SYSTEM_ACCOUNT_DISABLED: "Account suspended", SUPERSEDED: "Replaced by a newer key", ACTIVATION_FAILED: "Could not be activated",
};

/**
 * Devices (browsers) that can sign requests, as a Grid / Table collection with cursor paging and one-click revoke.
 * One component for "My devices" and the administrator's per-person view: pass the right fetcher and revoke function.
 * `params` are the list filters (for the admin view {userId}); `currentDeviceId` marks "This browser".
 */
const DeviceList = ({ storageKey, caption, fetcher, params, onRevoke, currentDeviceId, showOwner = false }) => {
  const list = useCursorList(fetcher, params || {});
  const [pending, setPending] = useState(null);
  const [busy, setBusy] = useState(false);

  const confirm = async () => {
    setBusy(true);
    try {
      await onRevoke(pending);
      toast.success(`${pending.label} was revoked`, { position: "top-center" });
      list.reload();
    } catch (e) {
      toast.error((e && e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setPending(null);
      setBusy(false);
    }
  };

  const canRevoke = (d) => d.status === "ACTIVE" || d.status === "PENDING" || d.status === "RETIRING";
  const columns = [
    {
      key: "label", header: "Device",
      render: (d) => (
        <span>
          {d.label}
          {currentDeviceId && d.deviceId === currentDeviceId && <span className="ml-2 text-xs font-semibold text-qm-accent-700">This browser</span>}
        </span>
      ),
    },
    ...(showOwner ? [{ key: "username", header: "Person", render: (d) => d.username || "-" }] : []),
    { key: "status", header: "Status", render: (d) => <StatusBadge status={d.status} /> },
    { key: "createdAt", header: "Added", render: (d) => fmtDateTime(d.createdAt) },
    { key: "lastUsedAt", header: "Last used", render: (d) => fmtDateTime(d.lastUsedAt) },
    { key: "expiresAt", header: "Key expires", render: (d) => fmtDateTime(d.expiresAt) },
    { key: "revokedBy", header: "Revoked", render: (d) => (d.revokedAt ? `${fmtDateTime(d.revokedAt)} (${REVOKED_BY[d.revokedBy] || d.revokedBy || "-"})` : "-") },
    {
      key: "actions", header: "Actions",
      render: (d) =>
        canRevoke(d) ? (
          <ActionMenu label={`Actions for ${d.label}`} actions={[{ key: "revoke", label: "Revoke", danger: true, ariaLabel: `Revoke ${d.label}`, onClick: () => setPending(d) }]} />
        ) : (
          <span className="text-sm text-qm-muted-text">-</span>
        ),
    },
  ];

  return (
    <div>
      <CollectionView
        storageKey={storageKey} caption={caption} columns={columns} items={list.items} getKey={(d) => d.deviceId} loading={list.loading} error={list.error}
        hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No devices" emptyText="No browser has been registered yet."
      />
      <ConfirmModal
        open={!!pending} title={pending ? `Revoke ${pending.label}?` : ""} confirmLabel="Revoke" danger loading={busy} onConfirm={confirm} onCancel={() => setPending(null)}
        message="This browser can no longer sign its requests. It registers a new key the next time its owner signs in."
      />
    </div>
  );
};
export default DeviceList;
