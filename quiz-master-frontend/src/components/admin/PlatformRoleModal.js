import React, { useEffect, useState } from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import FormField from "../ui/FormField";
import adminServices from "../../services/adminServices";
import { apiMessage, hasAdminRole } from "../../lib/reportRules";

/**
 * Change the platform role of one account: tick or untick "Platform administrator", give a reason, confirm.
 * The server refuses removing your own administrator role and removing the last active administrator; its message is shown here.
 * onSaved(updatedUser) follows a successful change.
 */
const PlatformRoleModal = ({ user, onClose, onSaved }) => {
  const [admin, setAdmin] = useState(false);
  const [reason, setReason] = useState("");
  const [error, setError] = useState(null);
  const [reasonError, setReasonError] = useState(null);
  const [busy, setBusy] = useState(false);
  const wasAdmin = hasAdminRole(user);

  useEffect(() => {
    if (user) { setAdmin(hasAdminRole(user)); setReason(""); setError(null); setReasonError(null); }
  }, [user]);

  if (!user) return null;
  const name = [user.firstName, user.lastName].filter(Boolean).join(" ") || user.username;
  const changed = admin !== wasAdmin;
  const confirmLabel = !changed ? "No change" : admin ? "Make administrator" : "Remove administrator";

  const submit = async () => {
    if (!changed) return;
    if (!reason.trim()) { setReasonError("Say why the role is changed. It is recorded in the audit log."); return; }
    setBusy(true);
    setError(null);
    try {
      const updated = await adminServices.changePlatformRoles(user.userId, admin ? ["ADMIN", "USER"] : ["USER"], reason.trim());
      onSaved(updated);
    } catch (e) {
      const fields = (e.api && e.api.fields) || {};
      if (fields.reason) setReasonError(fields.reason);
      else setError(apiMessage(e, "Could not change the role."));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal
      open
      title={`Platform role of ${name}`}
      onClose={onClose}
      labelledBy="qm-role-title"
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>Cancel</Button>
          <Button variant={changed && !admin ? "danger" : "primary"} loading={busy} disabled={!changed} onClick={submit}>{confirmLabel}</Button>
        </>
      }
    >
      <p className="mb-qm-4 text-qm-muted-text">A platform administrator can see and change everything on the platform. The person is emailed about this change.</p>
      <label className="mb-qm-4 flex items-start gap-3">
        <input type="checkbox" className="mt-1 h-4 w-4" checked={admin} onChange={(e) => { setAdmin(e.target.checked); setError(null); }} />
        <span><span className="block font-semibold">Platform administrator</span><span className="text-sm text-qm-muted-text">{user.username} {wasAdmin ? "is" : "is not"} an administrator now.</span></span>
      </label>
      <FormField label="Reason" required as="textarea" rows={3} maxLength={500} value={reason} error={reasonError} onChange={(e) => { setReason(e.target.value); setReasonError(null); }} hint="Recorded in the audit log and sent to the person." />
      {error && <p role="alert" className="font-semibold text-qm-danger">{error}</p>}
    </Modal>
  );
};
export default PlatformRoleModal;
