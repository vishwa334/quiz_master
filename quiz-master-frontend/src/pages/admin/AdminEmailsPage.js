import React, { useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import StatusBadge from "../../components/ui/StatusBadge";
import FormField from "../../components/ui/FormField";
import FilterBar from "../../components/ui/FilterBar";
import Button from "../../components/ui/Button";
import EmailDetailModal from "../../components/email/EmailDetailModal";
import adminServices from "../../services/adminServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import usePageMeta from "../../lib/usePageMeta";
import { EMAIL_STATUSES, PROVIDER_LABELS, providerLabel, templateLabel } from "../../lib/emailLabels";
import { fmtDateTime } from "../../lib/format";

const STATUS_LABEL = { QUEUED: "Queued", SENDING: "Sending", RETRYING: "Retrying", SENT: "Sent", FAILED: "Failed", CANCELLED: "Cancelled" };

/** Platform admin email log: every email of every college, newest first. */
const AdminEmailsPage = () => {
  usePageMeta("Email log");
  const [status, setStatus] = useState("");
  const [provider, setProvider] = useState("");
  const [search, setSearch] = useState("");
  const q = useDebounced(search);
  const [openId, setOpenId] = useState(null);
  const list = useCursorList(adminServices.listEmails, { status, provider, q });

  const columns = [
    { key: "to", header: "Recipient", render: (e) => e.toAddress },
    { key: "template", header: "Type", render: (e) => templateLabel(e.template) },
    { key: "subject", header: "Subject", render: (e) => e.subject },
    { key: "status", header: "Status", render: (e) => <StatusBadge status={e.status} /> },
    { key: "provider", header: "Provider", render: (e) => providerLabel(e.providerUsed) },
    { key: "attempts", header: "Attempts", render: (e) => e.attempts },
    { key: "created", header: "Created", render: (e) => fmtDateTime(e.createdAt) },
    { key: "actions", header: "Details", render: (e) => <Button size="sm" variant="secondary" aria-label={`Open email to ${e.toAddress}: ${e.subject}`} onClick={() => setOpenId(e.id)}>Open</Button> },
  ];

  return (
    <div>
      <PageHeader title="Email log" subtitle="Every email the platform has queued or sent, newest first." />
      <FilterBar label="Filter emails">
        <FormField className="!mb-0 w-60" label="Search recipient or subject" type="search" value={search} onChange={(e) => setSearch(e.target.value)} />
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          {EMAIL_STATUSES.map((s) => <option key={s} value={s}>{STATUS_LABEL[s]}</option>)}
        </FormField>
        <FormField as="select" className="!mb-0" label="Provider" value={provider} onChange={(e) => setProvider(e.target.value)}>
          <option value="">All providers</option>
          {Object.entries(PROVIDER_LABELS).map(([k, v]) => <option key={k} value={k}>{v}</option>)}
        </FormField>
      </FilterBar>
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="admin-emails" caption="Email log" columns={columns} items={list.items} getKey={(e) => e.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No emails found" emptyText="Emails appear here once the platform sends them." />
      <EmailDetailModal emailId={openId} onClose={() => setOpenId(null)} onChanged={(row) => list.replace(row, (x) => x.id)} />
    </div>
  );
};
export default AdminEmailsPage;
