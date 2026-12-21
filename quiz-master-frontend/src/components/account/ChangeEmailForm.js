import React, { useState } from "react";
import { toast } from "react-toastify";
import Card from "../ui/Card";
import Button from "../ui/Button";
import FormField from "../ui/FormField";
import PasswordField from "../ui/PasswordField";
import accountServices from "../../services/accountServices";
import { apiMessage } from "../../lib/reportRules";

/**
 * Change my sign-in email. The new address is used only after its verification link is opened; until then the current address stays
 * (a notice also goes to the old address). `pendingEmail` shows the waiting change; onRequested(pendingEmail) follows a successful request.
 */
const ChangeEmailForm = ({ currentEmail, pendingEmail, onRequested }) => {
  const [newEmail, setNewEmail] = useState("");
  const [password, setPassword] = useState("");
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);

  const submit = async (e) => {
    e.preventDefault();
    const found = {};
    const wanted = newEmail.trim();
    if (!wanted) found.newEmail = "Enter your new email address.";
    else if (!/^\S+@\S+\.\S+$/.test(wanted)) found.newEmail = "Enter a valid email address.";
    else if (currentEmail && wanted.toLowerCase() === currentEmail.toLowerCase()) found.newEmail = "This is already your email address.";
    if (!password) found.currentPassword = "Enter your current password to confirm it is you.";
    setErrors(found);
    if (Object.keys(found).length) return;
    setBusy(true);
    try {
      const res = await accountServices.changeEmail(wanted, password);
      toast.success("Check your new inbox for the verification link.", { position: "top-center" });
      setNewEmail("");
      setPassword("");
      if (onRequested) onRequested((res && res.pendingEmail) || wanted);
    } catch (err) {
      const api = err.api || { message: "Could not start the change.", fields: {} };
      const fields = { ...(api.fields || {}) };
      if (fields.password && !fields.currentPassword) fields.currentPassword = fields.password;
      setErrors(Object.keys(fields).length ? { ...fields, form: null } : { form: apiMessage(err, "Could not start the change.") });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card className="mb-qm-6">
      <h2 className="text-lg font-bold">Change email address</h2>
      {pendingEmail && (
        <p role="status" className="mb-qm-3 mt-qm-2 rounded-qm border border-amber-200 bg-amber-50 p-qm-3 text-amber-900">
          Waiting for you to verify <strong>{pendingEmail}</strong>. Open the link we sent there. Until you do, you keep signing in with {currentEmail || "your current email"}.
        </p>
      )}
      <p className="mb-qm-4 text-qm-muted-text">We send a verification link to the new address and a notice to the old one. The change takes effect only after you open the link.</p>
      <form onSubmit={submit} noValidate aria-label="Change email address" className="max-w-md">
        <FormField label="New email address" type="email" autoComplete="email" maxLength={255} value={newEmail} onChange={(e) => { setNewEmail(e.target.value); setErrors({}); }} error={errors.newEmail} />
        <PasswordField label="Current password" autoComplete="current-password" value={password} onChange={(e) => { setPassword(e.target.value); setErrors({}); }} error={errors.currentPassword} />
        {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
        <Button type="submit" loading={busy}>Send verification link</Button>
      </form>
    </Card>
  );
};
export default ChangeEmailForm;
