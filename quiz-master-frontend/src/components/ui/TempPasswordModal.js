import React from "react";
import Modal from "./Modal";
import Button from "./Button";
import CopyButton from "./CopyButton";

/**
 * Shows a temporary password exactly once. The password lives only in the parent's state while this is open;
 * closing it must clear that state. It cannot be dismissed by Esc, only by the explicit button.
 */
const TempPasswordModal = ({ open, username, password, onClose }) => (
  <Modal
    open={open}
    title="Temporary password"
    dismissible={false}
    labelledBy="qm-temp-title"
    footer={<Button onClick={onClose}>I have saved it</Button>}
  >
    <p role="alert" className="mb-qm-4 rounded-qm bg-amber-100 p-qm-3 font-semibold text-amber-900">
      This password is shown only once. It cannot be shown again after you close this window. Copy it now and give it to the person.
    </p>
    {username && <p className="mb-qm-2 text-sm text-qm-muted-text">Username: <strong className="text-qm-text">{username}</strong></p>}
    <div className="flex flex-wrap items-center gap-qm-3">
      <code data-testid="temp-password" className="rounded-qm bg-slate-100 px-qm-3 py-qm-2 font-mono text-lg tracking-wide">{password}</code>
      <CopyButton value={password} label="Copy password" />
    </div>
    <p className="mt-qm-4 text-sm text-qm-muted-text">The person must choose a new password the first time they sign in.</p>
  </Modal>
);
export default TempPasswordModal;
