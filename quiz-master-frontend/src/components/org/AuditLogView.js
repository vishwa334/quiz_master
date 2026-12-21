import React, { useState } from "react";
import PageHeader from "../ui/PageHeader";
import CollectionView from "../ui/CollectionView";
import FormField from "../ui/FormField";
import FilterBar from "../ui/FilterBar";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import { fmtDateTime } from "../../lib/format";

/** Audit log table. `platform` adds the college and action filters (the college log is always one college). */
const AuditLogView = ({ fetcher, platform = false, title = "Audit log" }) => {
  const [action, setAction] = useState("");
  const [organisationId, setOrganisationId] = useState("");
  const a = useDebounced(action.trim().toUpperCase());
  const o = useDebounced(organisationId.trim());
  const list = useCursorList(fetcher, platform ? { action: a, organisationId: /^\d+$/.test(o) ? o : "" } : {});

  const columns = [
    { key: "at", header: "When (UTC)", render: (r) => fmtDateTime(r.at) },
    { key: "action", header: "Action", render: (r) => <code className="text-sm">{r.action}</code> },
    { key: "target", header: "Target", render: (r) => (r.targetType ? `${r.targetType} ${r.targetId ?? ""}` : "-") },
    { key: "actor", header: "By user", render: (r) => r.actorUserId ?? "-" },
    ...(platform ? [{ key: "org", header: "College", render: (r) => r.organisationId ?? "-" }] : []),
    { key: "details", header: "Details", render: (r) => r.details || "-" },
  ];

  return (
    <div>
      <PageHeader title={title} subtitle="Newest first. Passwords and secrets are never recorded." />
      {platform && (
        <FilterBar label="Filter audit log">
          <FormField className="!mb-0" label="Action" placeholder="for example ORG_APPROVED" value={action} onChange={(e) => setAction(e.target.value)} />
          <FormField className="!mb-0" label="College ID" inputMode="numeric" value={organisationId} onChange={(e) => setOrganisationId(e.target.value)} />
        </FilterBar>
      )}
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey={platform ? "admin-audit" : "college-audit"} caption={title} columns={columns} items={list.items} getKey={(r) => r.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No audit entries" emptyText="Entries appear here as things change." />
    </div>
  );
};
export default AuditLogView;
