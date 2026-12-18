import React, { useEffect, useRef } from "react";
import Button from "./Button";

/** Accessible confirm dialog: Esc cancels, focus moves into the dialog and returns on close. */
const ConfirmModal = ({ open, title, message, confirmLabel = "Confirm", cancelLabel = "Cancel", danger = false, loading = false, onConfirm, onCancel }) => {
  const cancelRef = useRef(null);
  useEffect(() => {
    if (!open) return undefined;
    const previous = document.activeElement;
    if (cancelRef.current) cancelRef.current.focus();
    const onKey = (e) => {
      if (e.key === "Escape") onCancel && onCancel();
    };
    document.addEventListener("keydown", onKey);
    return () => {
      document.removeEventListener("keydown", onKey);
      if (previous && previous.focus) previous.focus();
    };
  }, [open, onCancel]);
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-slate-900/50 p-qm-4">
      <div role="dialog" aria-modal="true" aria-labelledby="qm-confirm-title" className="w-full max-w-md rounded-qm bg-qm-surface p-qm-6 shadow-qm-md">
        <h2 id="qm-confirm-title" className="text-lg font-bold">{title}</h2>
        {message && <p className="mt-2 text-qm-muted-text">{message}</p>}
        <div className="mt-qm-6 flex justify-end gap-qm-2">
          <Button ref={cancelRef} variant="ghost" onClick={onCancel}>{cancelLabel}</Button>
          <Button variant={danger ? "danger" : "primary"} loading={loading} onClick={onConfirm}>{confirmLabel}</Button>
        </div>
      </div>
    </div>
  );
};
export default ConfirmModal;
