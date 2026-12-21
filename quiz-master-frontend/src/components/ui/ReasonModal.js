import React, { useEffect, useState } from "react";
import Modal from "./Modal";
import Button from "./Button";
import FormField from "./FormField";

/** Asks for a reason (optional, or required with `required`) (max 500 characters) before a reject / suspend action. */
const ReasonModal = ({ open, title, message, confirmLabel, loading = false, required = false, error, onConfirm, onCancel }) => {
  const [reason, setReason] = useState("");
  const [missing, setMissing] = useState(false);
  useEffect(() => {
    if (open) { setReason(""); setMissing(false); }
  }, [open]);
  return (
    <Modal
      open={open}
      title={title}
      onClose={onCancel}
      labelledBy="qm-reason-title"
      footer={
        <>
          <Button variant="ghost" onClick={onCancel}>Cancel</Button>
          <Button variant="danger" loading={loading} onClick={() => { if (required && !reason.trim()) { setMissing(true); return; } onConfirm(reason.trim()); }}>{confirmLabel}</Button>
        </>
      }
    >
      {message && <p className="mb-qm-4 text-qm-muted-text">{message}</p>}
      <FormField label={required ? "Reason" : "Reason (optional)"} required={required} as="textarea" rows={3} maxLength={500} value={reason} onChange={(e) => { setReason(e.target.value); setMissing(false); }} hint="Recorded in the audit log." error={missing ? "Give a reason." : error} />
    </Modal>
  );
};
export default ReasonModal;
