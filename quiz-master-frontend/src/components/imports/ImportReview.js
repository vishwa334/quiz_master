import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import Button from "../ui/Button";
import StatCard from "../ui/StatCard";
import StatusBadge from "../ui/StatusBadge";
import ConfirmModal from "../ui/ConfirmModal";
import LoadingBlock from "../ui/LoadingBlock";
import ImportRowsTable from "./ImportRowsTable";
import CredentialsPanel from "./CredentialsPanel";
import orgServices from "../../services/orgServices";
import { saveBlob } from "../../lib/download";
import { fmtDate, fmtDateTime } from "../../lib/format";

/**
 * One import from preview to result. State machine: PREVIEWED -> IMPORTED | CANCELLED | EXPIRED (server decides).
 * Used by the wizard (steps 3-5, given the freshly uploaded `initial`) and by the detail page (loads by id).
 */
const ImportReview = ({ importId, initial, onChange }) => {
  const [view, setView] = useState(initial || null);
  const [error, setError] = useState(null);
  const [confirm, setConfirm] = useState(null); // "import" | "cancel"
  const [busy, setBusy] = useState(false);
  const id = view ? view.id : importId;

  const update = useCallback((next) => {
    setView(next);
    if (onChange) onChange(next);
  }, [onChange]);

  useEffect(() => {
    if (initial || !importId) return;
    let live = true;
    orgServices.getImport(importId).then((v) => live && setView(v)).catch((e) => live && setError((e.api && e.api.message) || "Could not load this import."));
    return () => { live = false; };
  }, [importId, initial]);

  if (error) return <p role="alert" className="font-semibold text-qm-danger">{error}</p>;
  if (!view) return <LoadingBlock loading />;

  const previewed = view.status === "PREVIEWED";
  const imported = view.status === "IMPORTED";
  const importable = view.validRows + view.existingUserRows;

  const run = async () => {
    setBusy(true);
    try {
      const next = confirm === "import" ? await orgServices.commitImport(id) : await orgServices.cancelImport(id);
      update(next);
      toast.success(confirm === "import" ? "Import finished." : "Import cancelled.", { position: "top-center" });
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setConfirm(null);
      setBusy(false);
    }
  };

  const downloadErrors = async () => {
    try {
      saveBlob(await orgServices.downloadImportErrors(id), `import-${id}-errors.csv`);
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not download the errors file.", { position: "top-center" });
    }
  };

  return (
    <div>
      <div className="mb-qm-4 flex flex-wrap items-center gap-qm-3">
        <h2 className="text-lg font-bold">{view.fileName}</h2>
        <StatusBadge status={view.status} />
        <span className="text-sm text-qm-muted-text">
          Uploaded {fmtDateTime(view.createdAt)}{view.createdByName ? ` by ${view.createdByName}` : ""}
          {previewed && view.expiresAt ? ` - preview expires ${fmtDateTime(view.expiresAt)}` : ""}
        </span>
      </div>

      <div className="mb-qm-6 grid grid-cols-2 gap-qm-3 md:grid-cols-4" aria-label="Import summary">
        {imported ? (
          <>
            <StatCard label="Accounts created" value={view.createdCount} />
            <StatCard label="Existing people added" value={view.addedCount} />
            <StatCard label="Rows skipped" value={view.skippedCount} />
            <StatCard label="Rows in file" value={view.totalRows} />
          </>
        ) : (
          <>
            <StatCard label="Rows in file" value={view.totalRows} />
            <StatCard label="New accounts" value={view.validRows} hint="Will be created" />
            <StatCard label="Existing people" value={view.existingUserRows} hint="Will be added to this college" />
            <StatCard label="Rows with errors" value={view.errorRows} hint="Will be skipped" />
          </>
        )}
      </div>

      {imported && <CredentialsPanel view={view} onChange={update} />}

      {view.status === "CANCELLED" && <p className="mb-qm-4 text-qm-muted-text">This import was cancelled. Nobody was added.</p>}
      {view.status === "EXPIRED" && <p className="mb-qm-4 text-qm-muted-text">This preview expired on {fmtDate(view.expiresAt)}. Upload the file again to import.</p>}

      {previewed && (
        <div className="mb-qm-4 flex flex-wrap items-center gap-qm-2">
          <Button onClick={() => setConfirm("import")} disabled={importable === 0}>
            Import {importable} {importable === 1 ? "person" : "people"}
          </Button>
          {view.errorRows > 0 && <Button variant="secondary" onClick={downloadErrors}>Download errors (CSV)</Button>}
          <Button variant="ghost" onClick={() => setConfirm("cancel")}>Cancel import</Button>
          {importable === 0 && <span className="text-sm text-qm-muted-text">There are no valid rows to import. Fix the file and upload it again.</span>}
        </div>
      )}
      {!previewed && view.errorRows > 0 && (
        <div className="mb-qm-4"><Button variant="secondary" onClick={downloadErrors}>Download errors (CSV)</Button></div>
      )}

      <ImportRowsTable importId={id} showResult={imported} />

      <ConfirmModal
        open={confirm === "import"}
        title={`Import ${importable} ${importable === 1 ? "person" : "people"}?`}
        message={`${view.validRows} new accounts will be created and ${view.existingUserRows} existing people added to your college. ${view.errorRows} rows with errors will be skipped. New accounts get temporary passwords you can download once.`}
        confirmLabel="Import"
        loading={busy}
        onConfirm={run}
        onCancel={() => setConfirm(null)}
      />
      <ConfirmModal
        open={confirm === "cancel"}
        title="Cancel this import?"
        message="Nobody will be created or added. You can upload the file again later."
        confirmLabel="Cancel import"
        cancelLabel="Keep it"
        danger
        loading={busy}
        onConfirm={run}
        onCancel={() => setConfirm(null)}
      />
    </div>
  );
};
export default ImportReview;
