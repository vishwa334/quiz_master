import React, { useState } from "react";
import { toast } from "react-toastify";
import Modal from "../ui/Modal";
import ConfirmModal from "../ui/ConfirmModal";
import Button from "../ui/Button";
import DataTable from "../ui/DataTable";
import siteContentServices from "../../services/siteContentServices";
import useCursorList from "../../lib/useCursorList";
import { fmtDate } from "../../lib/format";

/** Published versions of a section (newest first, cursor paged). Restore copies a version into the draft only. */
const SectionHistoryModal = ({ open, page, section, label, onClose, onRestored }) => {
  const { items, loading, error, hasMore, loadMore } = useCursorList(
    (p) => siteContentServices.history(page, section, p), {}, { limit: 10, enabled: open }
  );
  const [target, setTarget] = useState(null);
  const [busy, setBusy] = useState(false);

  const restore = async () => {
    setBusy(true);
    try {
      const updated = await siteContentServices.restore(page, section, target.version);
      toast.success(`Version ${target.version} copied into the draft. Publish to make it live.`, { position: "top-center" });
      setTarget(null);
      onRestored(updated);
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not restore this version.", { position: "top-center" });
    } finally {
      setBusy(false);
    }
  };

  const columns = [
    { key: "version", header: "Version", render: (r) => `v${r.version}` },
    { key: "publishedAt", header: "Published", render: (r) => fmtDate(r.publishedAt) },
    { key: "publishedBy", header: "By", render: (r) => r.publishedBy || "-" },
    { key: "act", header: "Action", render: (r) => <Button size="sm" variant="secondary" onClick={() => setTarget(r)} aria-label={`Restore version ${r.version} into the draft`}>Restore into draft</Button> },
  ];

  return (
    <Modal open={open} title={`History: ${label}`} onClose={onClose} wide labelledBy="qm-history-title">
      {error ? <p role="alert" className="font-semibold text-qm-danger">{error}</p> : (
        <DataTable
          caption="Published versions"
          columns={columns}
          rows={items}
          getRowId={(r) => r.version}
          loading={loading}
          hasMore={hasMore}
          onLoadMore={loadMore}
          emptyTitle="Nothing published yet"
          emptyText="Versions appear here each time you publish."
        />
      )}
      <ConfirmModal
        open={!!target}
        title="Restore this version?"
        message={target ? `Version ${target.version} replaces your current draft. Nothing goes live until you publish.` : ""}
        confirmLabel="Restore into draft"
        loading={busy}
        onConfirm={restore}
        onCancel={() => setTarget(null)}
      />
    </Modal>
  );
};
export default SectionHistoryModal;
