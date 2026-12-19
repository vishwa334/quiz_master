import React, { useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import PublicLayout from "./public/PublicLayout";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import PasswordField from "../components/ui/PasswordField";
import recoveryServices from "../services/recoveryServices";

/** Public: choose a new password with the token from the email link. The token is never shown or logged. */
const ResetPasswordPage = () => {
  const token = new URLSearchParams(useLocation().search).get("token") || "";
  const navigate = useNavigate();
  const [form, setForm] = useState({ next: "", confirm: "" });
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [invalid, setInvalid] = useState(false);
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
      await recoveryServices.resetPassword(token, form.next);
      toast.success("Password changed. Log in with your new password.", { position: "top-center" });
      navigate("/login", { replace: true });
    } catch (err) {
      const api = (err && err.api) || {};
      if (api.code === "TOKEN_INVALID") setInvalid(true);
      else setErrors({ next: api.fields && api.fields.newPassword, form: api.message || "Could not change the password. Please try again." });
    } finally {
      setBusy(false);
    }
  };

  const linkBad = !token || invalid;
  return (
    <PublicLayout title="Choose a new password" description="Choose a new Quiz Master password." narrow>
      <Card>
        <h1 className="text-2xl font-bold">Choose a new password</h1>
        {linkBad ? (
          <div className="mt-qm-4">
            <p role="alert" className="rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">
              This link is not valid any more. It may have expired or already been used.
            </p>
            <p className="mt-qm-4"><Link to="/forgot-password" className="font-semibold text-qm-primary">Ask for a new link</Link></p>
          </div>
        ) : (
          <form onSubmit={submit} noValidate className="mt-qm-6">
            <PasswordField label="New password" required minLength={8} maxLength={72} autoComplete="new-password" hint="8 to 72 characters. A longer phrase is stronger." value={form.next} onChange={set("next")} error={errors.next} />
            <PasswordField label="Confirm new password" required autoComplete="new-password" value={form.confirm} onChange={set("confirm")} error={errors.confirm} />
            {errors.form && !errors.next && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
            <Button type="submit" loading={busy} className="w-full">Change password</Button>
          </form>
        )}
      </Card>
    </PublicLayout>
  );
};
export default ResetPasswordPage;
