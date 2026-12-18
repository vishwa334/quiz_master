import React, { useState } from "react";
import { Link } from "react-router-dom";
import PageHeader from "../../../components/ui/PageHeader";
import Button from "../../../components/ui/Button";
import CollectionView from "../../../components/ui/CollectionView";
import FormField from "../../../components/ui/FormField";
import FilterBar from "../../../components/ui/FilterBar";
import StatusBadge from "../../../components/ui/StatusBadge";
import ActionMenu from "../../../components/ui/ActionMenu";
import adminServices from "../../../services/adminServices";
import useCursorList from "../../../lib/useCursorList";
import useDebounced from "../../../lib/useDebounced";
import useCollegeActions from "../../../components/org/useCollegeActions";
import { fmtDate } from "../../../lib/format";

const STATUS_OPTIONS = ["ACTIVE", "APPLIED", "SUSPENDED", "REJECTED"];

/** Colleges table shared by the Colleges screen and the Applications screen (fixed status = APPLIED). */
const CollegeListView = ({ title, subtitle, fixedStatus, showCreate }) => {
  const [status, setStatus] = useState("");
  const [search, setSearch] = useState("");
  const q = useDebounced(search);
  const effective = fixedStatus || status;
  const list = useCursorList(adminServices.listColleges, { status: effective, q });
  const { actionsFor, modals } = useCollegeActions((updated) => {
    // A move can take the row out of a filtered list (for example an approved application).
    if (effective && updated.status !== effective) list.setItems((old) => old.filter((c) => c.id !== updated.id));
    else list.replace(updated, (c) => c.id);
  });

  const columns = [
    { key: "name", header: "College", render: (c) => <Link to={`/admin/colleges/${c.id}`} className="font-semibold text-qm-primary">{c.name}</Link> },
    { key: "status", header: "Status", render: (c) => <StatusBadge status={c.status} /> },
    { key: "contactEmail", header: "Contact", render: (c) => c.contactEmail || "-" },
    { key: "createdAt", header: "Created", render: (c) => fmtDate(c.createdAt) },
    { key: "actions", header: "Actions", render: (c) => <ActionMenu label={`Actions for ${c.name}`} actions={actionsFor(c)} /> },
  ];

  return (
    <div>
      <PageHeader title={title} subtitle={subtitle} actions={showCreate && <Button to="/admin/colleges/new">Create college</Button>} />
      <FilterBar label="Filter colleges">
        <FormField className="!mb-0 w-64" label="Search by name" type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
        {!fixedStatus && (
          <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="">All statuses</option>
            {STATUS_OPTIONS.map((s) => <option key={s} value={s}>{s.charAt(0) + s.slice(1).toLowerCase()}</option>)}
          </FormField>
        )}
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey={fixedStatus ? "applications" : "colleges"}
        caption={title}
        columns={columns}
        items={list.items}
        getKey={(c) => c.id}
        loading={list.loading}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle={fixedStatus === "APPLIED" ? "No applications waiting" : "No colleges found"}
        emptyText={fixedStatus === "APPLIED" ? "New college applications will appear here for approval." : "Try another search, or create a college."}
      />
      {modals}
    </div>
  );
};
export default CollegeListView;
