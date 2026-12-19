import React, { useEffect, useRef, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import CollectionView from "../../components/ui/CollectionView";
import StatusBadge from "../../components/ui/StatusBadge";
import ActionMenu from "../../components/ui/ActionMenu";
import analyticsServices from "../../services/analyticsServices";
import useCursorList from "../../lib/useCursorList";
import { saveBlob } from "../../lib/download";
import { fmtDate } from "../../lib/format";
import { apiMessage, EXTENSION_OF } from "../../lib/reportRules";
import usePageMeta from "../../lib/usePageMeta";

const fmtSize = (n) => (n == null ? "-" : n >= 1048576 ? `${(n / 1048576).toFixed(1)} MB` : `${Math.max(1, Math.round(n / 1024))} KB`);
const ACTIVE = ["QUEUED", "RUNNING"];
const POLL_MS = 10000;

/** "My exports": reports that were big enough to be prepared in the background. Download while the status is Ready; files expire after 7 days. */
const MyExportsPage = () => {
  usePageMeta("My exports");
  const list = useCursorList(analyticsServices.listExports, {}, { limit: 20 });
  const [busyId, setBusyId] = useState(null);
  const reload = useRef(list.reload);
  reload.current = list.reload;
  const anyActive = list.items.some((x) => ACTIVE.includes(x.status));

  // While something is still being prepared, look again every few seconds.
  useEffect(() => {
    if (!anyActive) return undefined;
    const t = setInterval(() => reload.current(), POLL_MS);
    return () => clearInterval(t);
  }, [anyActive]);

  const download = async (x) => {
    setBusyId(x.id);
    try {
      const blob = await analyticsServices.downloadExport(x.id);
      saveBlob(blob, `${x.reportKey}-${fmtDate(x.createdAt)}.${EXTENSION_OF[String(x.format).toUpperCase()] || String(x.format).toLowerCase()}`);
    } catch (e) {
      toast.error(apiMessage(e, "Could not download this export."), { position: "top-center" });
      if (e.api && (e.api.status === 410 || e.api.status === 409)) list.reload();
    } finally {
      setBusyId(null);
    }
  };

  const columns = [
    { key: "reportTitle", header: "Report", render: (x) => <span className="font-semibold">{x.reportTitle || x.reportKey}</span> },
    { key: "format", header: "Format", render: (x) => String(x.format || "").toUpperCase() },
    { key: "status", header: "Status", render: (x) => <StatusBadge status={x.status} /> },
    { key: "rowCount", header: "Rows", render: (x) => (x.rowCount == null ? "-" : x.rowCount.toLocaleString("en-IN")) },
    { key: "sizeBytes", header: "Size", render: (x) => fmtSize(x.sizeBytes) },
    { key: "createdAt", header: "Requested", render: (x) => fmtDate(x.createdAt) },
    { key: "expiresAt", header: "Available until", render: (x) => (x.status === "FAILED" ? "-" : fmtDate(x.expiresAt)) },
    {
      key: "actions", header: "Actions",
      render: (x) => (x.status === "FAILED" && x.error ? (
        <span className="text-sm text-qm-danger" title={x.error}>Failed. Request it again from the report.</span>
      ) : (
        <ActionMenu
          label={`Actions for ${x.reportTitle || x.reportKey} export`}
          actions={[{ key: "download", label: "Download", ariaLabel: `Download ${x.reportTitle || x.reportKey}`, disabled: x.status !== "DONE" || busyId === x.id, onClick: () => download(x) }]}
        />
      )),
    },
  ];

  return (
    <div>
      <PageHeader title="My exports" subtitle="Large reports are prepared in the background and kept for 7 days. We also email you when one is ready." actions={<Button variant="secondary" to="/reports">Reports</Button>} />
      <CollectionView
        storageKey="my-exports"
        caption="My exports"
        columns={columns}
        items={list.items}
        getKey={(x) => x.id}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        toolbar={<Button size="sm" variant="ghost" onClick={list.reload}>Refresh</Button>}
        emptyTitle="No exports yet"
        emptyText="When you export a large report, it appears here."
        emptyAction={<Button to="/reports">Open reports</Button>}
      />
    </div>
  );
};
export default MyExportsPage;
