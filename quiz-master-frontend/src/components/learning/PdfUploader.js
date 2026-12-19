import React, { useRef, useState } from "react";
import Button from "../ui/Button";
import learningServices from "../../services/learningServices";
import { checkPdf, fmtBytes, learningMessage } from "../../lib/learningRules";
import { fmtDateTime } from "../../lib/format";

/**
 * PDF upload for a note: shows the current file (name, size, pages, replaced count), uploads a new or replacing file with a
 * progress bar. `itemId` must exist (a note is saved as a draft first). onUploaded(updatedItem) follows a successful upload.
 */
const PdfUploader = ({ itemId, file, disabled = false, maxMb = 20, onUploaded }) => {
  const input = useRef(null);
  const [progress, setProgress] = useState(null);
  const [problem, setProblem] = useState(null);

  const pick = async (e) => {
    const chosen = e.target.files && e.target.files[0];
    e.target.value = "";
    if (!chosen) return;
    const bad = checkPdf(chosen, maxMb);
    setProblem(bad);
    if (bad) return;
    setProgress(0);
    try {
      const updated = await learningServices.uploadFile(itemId, chosen, setProgress);
      onUploaded(updated);
    } catch (err) {
      setProblem(learningMessage(err, "Upload failed. Please try again."));
    } finally {
      setProgress(null);
    }
  };

  const busy = progress !== null;
  return (
    <div className="mb-qm-4 rounded-qm border border-qm-border p-qm-4">
      <p className="mb-1 text-sm font-semibold">PDF file</p>
      {file ? (
        <div className="flex flex-wrap items-center gap-qm-3 text-sm">
          {file.thumbnailUrl && <img src={file.thumbnailUrl} alt="First page" className="h-20 w-auto rounded-qm border border-qm-border" />}
          <div>
            <p className="font-semibold">{file.originalName}</p>
            <p className="text-qm-muted-text">{fmtBytes(file.sizeBytes)}{file.pageCount ? `, ${file.pageCount} pages` : ""} | uploaded {fmtDateTime(file.uploadedAt)}{file.replacedCount ? ` | replaced ${file.replacedCount} time${file.replacedCount === 1 ? "" : "s"}` : ""}</p>
          </div>
        </div>
      ) : (
        <p className="text-sm text-qm-muted-text">No file yet. A note needs a PDF before it can be submitted or published.</p>
      )}
      <input ref={input} type="file" accept="application/pdf,.pdf" className="sr-only" aria-label="Choose PDF file" onChange={pick} disabled={disabled || busy} />
      <div className="mt-qm-3 flex flex-wrap items-center gap-qm-2">
        <Button variant="secondary" disabled={disabled || busy || !itemId} onClick={() => input.current && input.current.click()}>{file ? "Replace PDF" : "Upload PDF"}</Button>
        <span className="text-sm text-qm-muted-text">PDF only, up to {maxMb} MB. Replacing keeps the views and downloads.</span>
      </div>
      {busy && (
        <div className="mt-qm-3" role="progressbar" aria-label="Upload progress" aria-valuemin={0} aria-valuemax={100} aria-valuenow={progress}>
          <div className="h-2 w-full overflow-hidden rounded-full bg-slate-200"><div className="h-2 bg-qm-primary transition-all" style={{ width: `${progress}%` }} /></div>
          <p className="mt-1 text-sm text-qm-muted-text">Uploading... {progress}%</p>
        </div>
      )}
      {problem && <p role="alert" className="mt-qm-2 text-sm font-semibold text-qm-danger">{problem}</p>}
    </div>
  );
};
export default PdfUploader;
