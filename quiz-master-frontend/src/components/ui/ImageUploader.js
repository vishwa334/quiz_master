import React, { useEffect, useRef, useState } from "react";
import { toast } from "react-toastify";
import Button from "./Button";
import ConfirmModal from "./ConfirmModal";
import cx from "./cx";
import SecureImage from "./SecureImage";
import { checkImageFile, IMAGE_RULES } from "../../content/siteContentSchema";

/**
 * Single-image upload (profile photo, college logo): shows the current image or a fallback, previews the chosen file
 * (square, centred crop for round images) before sending, and removes after a confirmation.
 * onUpload(file) -> {url}; onRemove() -> {url}. Both resolve to the new address (null = none). `onChange(url)` follows.
 */
const ImageUploader = ({ label, imageUrl, fallback, round = true, onUpload, onRemove, onChange, disabled = false, removeLabel }) => {
  const input = useRef(null);
  const [file, setFile] = useState(null);
  const [preview, setPreview] = useState(null);
  const [problem, setProblem] = useState(null);
  const [busy, setBusy] = useState(false);
  const [confirm, setConfirm] = useState(false);

  useEffect(() => {
    if (!file) { setPreview(null); return undefined; }
    const url = typeof URL.createObjectURL === "function" ? URL.createObjectURL(file) : null;
    setPreview(url);
    return () => { if (url && typeof URL.revokeObjectURL === "function") URL.revokeObjectURL(url); };
  }, [file]);

  const pick = (e) => {
    const chosen = e.target.files && e.target.files[0];
    e.target.value = "";
    if (!chosen) return;
    const bad = checkImageFile(chosen);
    setProblem(bad);
    setFile(bad ? null : chosen);
  };

  const send = async () => {
    setBusy(true);
    setProblem(null);
    try {
      const res = await onUpload(file);
      setFile(null);
      toast.success(`${label} saved`, { position: "top-center" });
      if (onChange) onChange(res ? res.url : null);
    } catch (err) {
      setProblem((err.api && err.api.message) || "Upload failed. Please try again.");
    } finally {
      setBusy(false);
    }
  };

  const remove = async () => {
    setBusy(true);
    setProblem(null);
    try {
      const res = await onRemove();
      setConfirm(false);
      toast.success(`${label} removed`, { position: "top-center" });
      if (onChange) onChange(res ? res.url : null);
    } catch (err) {
      setConfirm(false);
      setProblem((err.api && err.api.message) || "Could not remove it. Please try again.");
    } finally {
      setBusy(false);
    }
  };

  const shown = preview || imageUrl;
  const frame = cx("h-24 w-24 shrink-0 overflow-hidden border border-qm-border bg-slate-50", round ? "rounded-full" : "rounded-qm");
  const inputId = `qm-img-${label.replace(/\s+/g, "-").toLowerCase()}`;
  return (
    <div className="flex flex-wrap items-center gap-qm-4">
      <div className={frame}>
        {shown ? <SecureImage src={shown} alt={preview ? `New ${label.toLowerCase()} preview` : `Current ${label.toLowerCase()}`} className="h-full w-full object-cover object-center" fallback={fallback} /> : fallback}
      </div>
      <div className="min-w-0">
        <input ref={input} id={inputId} type="file" accept="image/png,image/jpeg,image/webp" className="sr-only" aria-label={`Choose ${label.toLowerCase()} file`} onChange={pick} disabled={disabled || busy} />
        <div className="flex flex-wrap gap-qm-2">
          {file ? (
            <>
              <Button loading={busy} onClick={send}>Save {label.toLowerCase()}</Button>
              <Button variant="ghost" disabled={busy} onClick={() => { setFile(null); setProblem(null); }}>Cancel</Button>
            </>
          ) : (
            <>
              <Button variant="secondary" disabled={disabled || busy} onClick={() => input.current && input.current.click()}>{imageUrl ? `Change ${label.toLowerCase()}` : `Upload ${label.toLowerCase()}`}</Button>
              {imageUrl && onRemove && <Button variant="ghost" disabled={disabled || busy} onClick={() => setConfirm(true)}>{removeLabel || `Remove ${label.toLowerCase()}`}</Button>}
            </>
          )}
        </div>
        <p className="mt-1 text-sm text-qm-muted-text">{IMAGE_RULES}</p>
        {problem && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{problem}</p>}
      </div>
      <ConfirmModal open={confirm} title={`Remove ${label.toLowerCase()}?`} message="You can upload another one at any time." confirmLabel="Remove" danger loading={busy} onConfirm={remove} onCancel={() => setConfirm(false)} />
    </div>
  );
};
export default ImageUploader;
