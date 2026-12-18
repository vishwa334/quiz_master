import React, { useEffect, useState } from "react";
import Modal from "./Modal";
import Button from "./Button";
import FormField from "./FormField";

/** Asks for an optional reason (max 500 characters) before a reject / suspend action. */
const ReasonModal = ({ open, title, message, confirmLabel, loading = false, onConfirm, onCancel }) => {
  const [reason, setReason] = useState("");
  useEffect(() => {
    if (open) setReason("");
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
          <Button variant="danger" loading={loading} onClick={() => onConfirm(reason.trim())}>{confirmLabel}</Button>
        </>
      }
    >
      {message && <p className="mb-qm-4 text-qm-muted-text">{message}</p>}
      <FormField label="Reason (optional)" as="textarea" rows={3} maxLength={500} value={reason} onChange={(e) => setReason(e.target.value)} hint="Recorded in the audit log." />
    </Modal>
  );
};
export default ReasonModal;
