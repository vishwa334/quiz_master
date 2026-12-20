import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import PageHeader from "../components/ui/PageHeader";
import PasswordField from "../components/ui/PasswordField";
import accountServices, { readApiError } from "../services/accountServices";
import useSession from "../lib/useSession";
import { dashboardPath, updateSession } from "../lib/session";
import usePageMeta from "../lib/usePageMeta";

/** Change password. Forced (no menu, no skipping) when the account has a temporary password. */
const ChangePasswordPage = () => {
  usePageMeta("Change password");
  const { user, roleKey, mustChangePassword } = useSession();
  const navigate = useNavigate();
  const [form, setForm] = useState({ current: "", next: "", confirm: "" });
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (form.next.length < 8 || form.next.length > 72) next.next = "Use 8 to 72 characters";
    if (form.next !== form.confirm) next.confirm = "Passwords do not match";
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      const newToken = await accountServices.changePassword(form.current, form.next);
      updateSession(newToken ? { mustChangePassword: false, jwtToken: newToken } : { mustChangePassword: false });
      toast.success("Password changed", { position: "top-center" });
      navigate(dashboardPath(user, roleKey), { replace: true });
    } catch (err) {
      const { message, fields } = readApiError(err, "Could not change the password.");
      setErrors({ current: fields.currentPassword, next: fields.newPassword, form: message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="mx-auto max-w-lg">
      <PageHeader
        title="Change password"
        subtitle={mustChangePassword ? "You are using a temporary password. Choose a new one to continue." : "Choose a new password for your account."}
      />
      <Card>
        <form onSubmit={submit}>
          <PasswordField label="Current password" required autoComplete="current-password" value={form.current} onChange={set("current")} error={errors.current} />
          <PasswordField label="New password" required minLength={8} maxLength={72} autoComplete="new-password" hint="8 to 72 characters" value={form.next} onChange={set("next")} error={errors.next} />
          <PasswordField label="Confirm new password" required autoComplete="new-password" value={form.confirm} onChange={set("confirm")} error={errors.confirm} />
          {errors.form && !errors.current && !errors.next && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
          <Button type="submit" loading={busy}>Change password</Button>
        </form>
      </Card>
    </div>
  );
};
export default ChangePasswordPage;
