import React from "react";
import { Link } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import CollectionView from "../../components/ui/CollectionView";
import StatusBadge from "../../components/ui/StatusBadge";
import orgServices from "../../services/orgServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDateTime } from "../../lib/format";

const ImportsPage = () => {
  usePageMeta("Imports");
  const list = useCursorList(orgServices.listImports, {});
  const columns = [
    { key: "file", header: "File", render: (i) => <Link to={`/college/imports/${i.id}`} className="font-semibold">{i.fileName}</Link> },
    { key: "status", header: "Status", render: (i) => <StatusBadge status={i.status} /> },
    { key: "rows", header: "Rows", render: (i) => i.totalRows },
    { key: "result", header: "Result", render: (i) => (i.status === "IMPORTED" ? `${i.createdCount} created, ${i.addedCount} added, ${i.skippedCount} skipped` : `${i.validRows} new, ${i.existingUserRows} existing, ${i.errorRows} errors`) },
    { key: "by", header: "Uploaded by", render: (i) => i.createdByName || "-" },
    { key: "at", header: "Uploaded", render: (i) => fmtDateTime(i.createdAt) },
  ];
  return (
    <div>
      <PageHeader title="Imports" subtitle="Bulk member imports from CSV, newest first." actions={<Button to="/college/imports/new">Import from CSV</Button>} />
      {list.error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{list.error}</p>}
      <CollectionView storageKey="imports" caption="Imports" columns={columns} items={list.items} getKey={(i) => i.id} loading={list.loading} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No imports yet" emptyText="Import many teachers or students at once from a CSV file." />
    </div>
  );
};
export default ImportsPage;
