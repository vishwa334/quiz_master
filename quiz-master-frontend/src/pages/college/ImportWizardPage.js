import React, { useState } from "react";
import { Link } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import ImportSteps from "../../components/imports/ImportSteps";
import ImportReview from "../../components/imports/ImportReview";
import orgServices from "../../services/orgServices";
import { saveBlob } from "../../lib/download";
import usePageMeta from "../../lib/usePageMeta";

const MAX_BYTES = 1024 * 1024;

/** Client pre-check only; the server is the authority. Returns a message or null. */
export const checkFile = (file) => {
  if (!file) return "Choose a CSV file first.";
  if (!/\.csv$/i.test(file.name)) return "The file must be a .csv file.";
  if (file.size > MAX_BYTES) return "The file must be 1 MB or smaller.";
  if (file.size === 0) return "The file is empty.";
  return null;
};

/** Import from CSV: 1 template, 2 upload, 3 preview, 4 confirm, 5 result and one-time credentials. */
const ImportWizardPage = () => {
  usePageMeta("Import from CSV");
  const [file, setFile] = useState(null);
  const [fileError, setFileError] = useState(null);
  const [uploading, setUploading] = useState(false);
  const [view, setView] = useState(null);

  const step = !view ? 2 : view.status === "IMPORTED" ? 5 : 3;

  const template = async () => {
    try {
      saveBlob(await orgServices.downloadImportTemplate(), "member-import-template.csv");
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not download the template.", { position: "top-center" });
    }
  };

  const upload = async (e) => {
    e.preventDefault();
    const problem = checkFile(file);
    setFileError(problem);
    if (problem) return;
    setUploading(true);
    try {
      setView(await orgServices.uploadImport(file));
    } catch (err) {
      const api = err.api || {};
      setFileError((api.fields && api.fields.file) || api.message || "Could not upload the file.");
    } finally {
      setUploading(false);
    }
  };

  return (
    <div>
      <PageHeader
        title="Import people from CSV"
        subtitle="Add up to 1,000 teachers and students at once."
        actions={<Button variant="ghost" to="/college/imports">Import history</Button>}
      />
      <ImportSteps current={step} />
      {!view ? (
        <div className="grid gap-qm-4 md:grid-cols-2">
          <Card>
            <h2 className="text-lg font-bold">1. Get the template</h2>
            <p className="mt-1 text-qm-muted-text">Download the CSV template, fill one row per person and save it as CSV.</p>
            <div className="mt-qm-3"><Button variant="secondary" onClick={template}>Download template (CSV)</Button></div>
          </Card>
          <Card>
            <h2 className="text-lg font-bold">2. Upload your file</h2>
            <form onSubmit={upload} noValidate className="mt-qm-3">
              <FormField
                label="CSV file"
                type="file"
                accept=".csv,text/csv"
                error={fileError}
                hint="A .csv file up to 1 MB. Nothing is created until you confirm the preview."
                onChange={(e) => { setFile(e.target.files && e.target.files[0]); setFileError(null); }}
              />
              <Button type="submit" loading={uploading}>Upload and preview</Button>
            </form>
          </Card>
        </div>
      ) : (
        <>
          <ImportReview initial={view} onChange={setView} />
          {view.status !== "PREVIEWED" && (
            <div className="mt-qm-4 flex gap-qm-2">
              <Button to="/college/members" variant="secondary">Go to members</Button>
              <Button variant="ghost" to="/college/imports">Import history</Button>
            </div>
          )}
        </>
      )}
      <p className="mt-qm-6 text-sm"><Link to="/college/members">Back to members</Link></p>
    </div>
  );
};
export default ImportWizardPage;
