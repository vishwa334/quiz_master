import React, { useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import StatCard from "../../components/ui/StatCard";
import StatusBadge from "../../components/ui/StatusBadge";
import Badge from "../../components/ui/Badge";
import ConfirmModal from "../../components/ui/ConfirmModal";
import CollectionView from "../../components/ui/CollectionView";
import ImportSteps from "../../components/imports/ImportSteps";
import { checkFile } from "../college/ImportWizardPage";
import quizManageServices from "../../services/quizManageServices";
import useCursorList from "../../lib/useCursorList";
import { saveBlob } from "../../lib/download";
import { apiMessage } from "../../lib/quizRules";
import usePageMeta from "../../lib/usePageMeta";

const OUTCOME = { VALID: ["success", "Valid"], ERROR: ["danger", "Error"] };
const RESULT = { CREATED: ["success", "Created"], SKIPPED: ["neutral", "Skipped"] };

const RowsTable = ({ importId, imported }) => {
  const [outcome, setOutcome] = useState("");
  const list = useCursorList((p) => quizManageServices.listImportRows(importId, p), { outcome }, { limit: 50 });
  const columns = [
    { key: "rowNo", header: "Row", render: (r) => r.rowNo },
    { key: "type", header: "Type", render: (r) => (r.cells && r.cells.type) || "-" },
    { key: "question", header: "Question", render: (r) => (r.cells && r.cells.question) || "-" },
    {
      key: "outcome", header: imported ? "Result" : "Check",
      render: (r) => {
        const [tone, label] = (imported && r.result ? RESULT[r.result] : OUTCOME[r.outcome]) || ["neutral", r.outcome];
        return <Badge tone={tone}>{label}</Badge>;
      },
    },
    {
      key: "errors", header: "Problems",
      render: (r) => {
        const entries = Object.entries(r.errors || {});
        return entries.length === 0 ? "-" : <ul className="list-disc pl-4 text-qm-danger">{entries.map(([f, m]) => <li key={f}><span className="font-semibold">{f}:</span> {m}</li>)}</ul>;
      },
    },
  ];
  return (
    <div>
      <FormField as="select" className="max-w-xs" label="Show rows" value={outcome} onChange={(e) => setOutcome(e.target.value)}>
        <option value="">All rows</option>
        <option value="VALID">Valid rows</option>
        <option value="ERROR">Rows with errors</option>
      </FormField>
      <CollectionView storageKey="question-import-rows" caption="Rows of the import" columns={columns} items={list.items} getKey={(r) => r.id} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No rows" emptyText="No rows match this filter." />
    </div>
  );
};

/** Import questions from CSV: template, upload, preview with row errors, commit (same flow as the member import). */
const QuestionImportPage = () => {
  usePageMeta("Import questions");
  const [file, setFile] = useState(null);
  const [fileError, setFileError] = useState(null);
  const [uploading, setUploading] = useState(false);
  const [view, setView] = useState(null);
  const [confirm, setConfirm] = useState(null);
  const [busy, setBusy] = useState(false);

  const imported = view && view.status === "IMPORTED";
  const step = !view ? 2 : imported ? 4 : 3;

  const template = async () => {
    try {
      saveBlob(await quizManageServices.importTemplate(), "question-import-template.csv");
    } catch (e) {
      toast.error(apiMessage(e.api, "Could not download the template."), { position: "top-center" });
    }
  };
  const upload = async (e) => {
    e.preventDefault();
    const problem = checkFile(file);
    setFileError(problem);
    if (problem) return;
    setUploading(true);
    try {
      setView(await quizManageServices.uploadImport(file));
    } catch (err) {
      const api = err.api || {};
      setFileError((api.fields && api.fields.file) || api.message || "Could not upload the file.");
    } finally {
      setUploading(false);
    }
  };
  const downloadErrors = async () => {
    try {
      saveBlob(await quizManageServices.importErrors(view.id), `question-import-${view.id}-errors.csv`);
    } catch (e) {
      toast.error(apiMessage(e.api, "Could not download the errors file."), { position: "top-center" });
    }
  };
  const run = async () => {
    setBusy(true);
    try {
      const next = confirm === "import" ? await quizManageServices.commitImport(view.id) : await quizManageServices.cancelImport(view.id);
      setView(next);
      toast.success(confirm === "import" ? "Import finished." : "Import cancelled.", { position: "top-center" });
    } catch (e) {
      toast.error(apiMessage(e.api), { position: "top-center" });
    } finally {
      setConfirm(null);
      setBusy(false);
    }
  };

  const previewed = view && view.status === "PREVIEWED";
  return (
    <div>
      <PageHeader title="Import questions from CSV" subtitle="Add up to 1,000 questions at once." actions={<Button variant="ghost" to="/manage/questions">Back to question bank</Button>} />
      <ImportSteps current={step} />
      {!view ? (
        <div className="grid gap-qm-4 md:grid-cols-2">
          <Card>
            <h2 className="text-lg font-bold">1. Get the template</h2>
            <p className="mt-1 text-qm-muted-text">Columns: type, question, option_1 to option_10, correct (for example 1;3 or true), accepted_answers (a|b), marks, negative_marks, explanation, category.</p>
            <div className="mt-qm-3"><Button variant="secondary" onClick={template}>Download template (CSV)</Button></div>
          </Card>
          <Card>
            <h2 className="text-lg font-bold">2. Upload your file</h2>
            <form onSubmit={upload} noValidate className="mt-qm-3">
              <FormField label="CSV file" type="file" accept=".csv,text/csv" error={fileError} hint="A .csv file up to 1 MB. Nothing is created until you confirm the preview."
                onChange={(e) => { setFile(e.target.files && e.target.files[0]); setFileError(null); }} />
              <Button type="submit" loading={uploading}>Upload and preview</Button>
            </form>
          </Card>
        </div>
      ) : (
        <div>
          <div className="mb-qm-4 flex flex-wrap items-center gap-qm-3">
            <h2 className="text-lg font-bold">{view.fileName}</h2>
            <StatusBadge status={view.status} />
          </div>
          <div className="mb-qm-6 grid grid-cols-2 gap-qm-3 md:grid-cols-4" aria-label="Import summary">
            {imported ? (
              <>
                <StatCard label="Questions created" value={view.createdCount} />
                <StatCard label="Rows skipped" value={view.skippedCount} />
                <StatCard label="Rows in file" value={view.totalRows} />
              </>
            ) : (
              <>
                <StatCard label="Rows in file" value={view.totalRows} />
                <StatCard label="Valid questions" value={view.validRows} hint="Will be created" />
                <StatCard label="Rows with errors" value={view.errorRows} hint="Will be skipped" />
              </>
            )}
          </div>
          {view.status === "CANCELLED" && <p className="mb-qm-4 text-qm-muted-text">This import was cancelled. Nothing was created.</p>}
          {view.status === "EXPIRED" && <p className="mb-qm-4 text-qm-muted-text">This preview expired. Upload the file again to import.</p>}
          <div className="mb-qm-4 flex flex-wrap items-center gap-qm-2">
            {previewed && <Button onClick={() => setConfirm("import")} disabled={view.validRows === 0}>Import {view.validRows} {view.validRows === 1 ? "question" : "questions"}</Button>}
            {view.errorRows > 0 && <Button variant="secondary" onClick={downloadErrors}>Download errors (CSV)</Button>}
            {previewed && <Button variant="ghost" onClick={() => setConfirm("cancel")}>Cancel import</Button>}
            {!previewed && <Button variant="secondary" to="/manage/questions">Go to question bank</Button>}
            {!previewed && <Button variant="ghost" onClick={() => { setView(null); setFile(null); }}>Import another file</Button>}
          </div>
          <RowsTable importId={view.id} imported={imported} />
        </div>
      )}
      <p className="mt-qm-6 text-sm"><Link to="/manage/questions">Back to question bank</Link></p>
      <ConfirmModal
        open={confirm === "import"}
        title={`Import ${view ? view.validRows : 0} questions?`}
        message={`${view ? view.errorRows : 0} rows with errors will be skipped.`}
        confirmLabel="Import"
        loading={busy}
        onConfirm={run}
        onCancel={() => setConfirm(null)}
      />
      <ConfirmModal open={confirm === "cancel"} title="Cancel this import?" message="Nothing will be created. You can upload the file again later." confirmLabel="Cancel import" cancelLabel="Keep it" danger loading={busy} onConfirm={run} onCancel={() => setConfirm(null)} />
    </div>
  );
};
export default QuestionImportPage;
