import React, { useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import FormField from "../../components/ui/FormField";
import FilterBar from "../../components/ui/FilterBar";
import StatusBadge from "../../components/ui/StatusBadge";
import ActionMenu from "../../components/ui/ActionMenu";
import useCreatorAdminActions from "../../components/creator/useCreatorAdminActions";
import creatorServices from "../../services/creatorServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDate } from "../../lib/format";

const STATUS_OPTIONS = ["ACTIVE", "SUSPENDED"];

/** Platform admin: individual creators, with suspend and reactivate. */
const AdminCreatorsPage = () => {
  usePageMeta("Creators");
  const [status, setStatus] = useState("");
  const [search, setSearch] = useState("");
  const q = useDebounced(search);
  const list = useCursorList(creatorServices.adminList, { status, q });
  const { actionsFor, modals } = useCreatorAdminActions((updated) => {
    if (status && updated.status !== status) list.setItems((old) => old.filter((c) => c.id !== updated.id));
    else list.replace(updated, (c) => c.id);
  });

  const columns = [
    { key: "displayName", header: "Creator", render: (c) => <span className="font-semibold">{c.displayName}</span> },
    { key: "slug", header: "Public link", render: (c) => <a href={`/creator/${c.slug}`} target="_blank" rel="noopener noreferrer" className="text-qm-primary">/creator/{c.slug}</a> },
    { key: "owner", header: "Owner", render: (c) => <span>{c.ownerUsername}<span className="block text-xs text-qm-muted-text">{c.ownerEmail}</span></span> },
    { key: "status", header: "Status", render: (c) => <StatusBadge status={c.status} /> },
    { key: "createdAt", header: "Created", render: (c) => fmtDate(c.createdAt) },
    { key: "actions", header: "Actions", render: (c) => <ActionMenu label={`Actions for ${c.displayName}`} actions={actionsFor(c)} /> },
  ];

  return (
    <div>
      <PageHeader title="Creators" subtitle="Independent creators on the platform." />
      <FilterBar label="Filter creators">
        <FormField className="!mb-0 w-64" label="Search name, link or owner" type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          {STATUS_OPTIONS.map((s) => <option key={s} value={s}>{s.charAt(0) + s.slice(1).toLowerCase()}</option>)}
        </FormField>
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="admin-creators"
        caption="Creators"
        columns={columns}
        items={list.items}
        getKey={(c) => c.id}
        loading={list.loading}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No creators found"
        emptyText="Creators appear here after they create a profile."
      />
      {modals}
    </div>
  );
};
export default AdminCreatorsPage;
