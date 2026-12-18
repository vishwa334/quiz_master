import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import StatusBadge from "../../components/ui/StatusBadge";
import orgServices from "../../services/orgServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { templateLabel } from "../../lib/emailLabels";
import { fmtDateTime } from "../../lib/format";

/** Emails sent to people of this college: recipient, kind, subject and status only. */
const CollegeEmailsPage = () => {
  usePageMeta("Emails");
  const list = useCursorList(orgServices.listEmails, {});
  const columns = [
    { key: "to", header: "Recipient", render: (e) => <span><span className="font-semibold">{e.toName || e.toAddress}</span>{e.toName && <span className="block text-sm text-qm-muted-text">{e.toAddress}</span>}</span> },
    { key: "template", header: "Type", render: (e) => templateLabel(e.template) },
    { key: "subject", header: "Subject", render: (e) => e.subject },
    { key: "status", header: "Status", render: (e) => <StatusBadge status={e.status} /> },
    { key: "created", header: "Created", render: (e) => fmtDateTime(e.createdAt) },
    { key: "sent", header: "Sent", render: (e) => fmtDateTime(e.sentAt) },
  ];
  return (
    <div>
      <PageHeader title="Emails" subtitle="Emails sent to people of your college, newest first." />
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="college-emails" caption="Emails" columns={columns} items={list.items} getKey={(e) => e.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No emails yet" emptyText="Invitations and import notices appear here." />
    </div>
  );
};
export default CollegeEmailsPage;
