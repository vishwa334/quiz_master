import React, { useState } from "react";
import { Link } from "react-router-dom";
import PublicLayout from "./public/PublicLayout";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import FormField from "../components/ui/FormField";
import recoveryServices from "../services/recoveryServices";

/** Public: ask for a password-reset link. The answer is always the same, so nobody can learn which accounts exist. */
const ForgotPasswordPage = () => {
  const [value, setValue] = useState("");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(false);
  const [error, setError] = useState("");

  const submit = async (e) => {
    e.preventDefault();
    if (!value.trim()) return setError("Enter your username or email address.");
    setError("");
    setBusy(true);
    try {
      await recoveryServices.forgotPassword(value.trim());
      setDone(true);
    } catch (err) {
      const api = err && err.api;
      setError(api && api.status === 429 ? "Too many requests. Please wait a while and try again." : (api && api.message) || "Could not send the request. Please try again.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <PublicLayout title="Forgot password" description="Get a link to choose a new Quiz Master password." narrow>
      <Card>
        <h1 className="text-2xl font-bold">Forgot your password?</h1>
        {done ? (
          <div role="status" className="mt-qm-4">
            <p className="rounded-qm bg-green-50 px-qm-4 py-qm-3 font-semibold text-green-900">
              If an account matches, a link to choose a new password has been sent to its email address. The link works for 60 minutes.
            </p>
            <p className="mt-qm-4"><Link to="/login" className="font-semibold text-qm-primary">Back to log in</Link></p>
          </div>
        ) : (
          <>
            <p className="mt-1 text-qm-muted-text">Enter your username or email address and we will email you a link to choose a new password.</p>
            <form onSubmit={submit} noValidate className="mt-qm-6">
              <FormField label="Username or email" required autoComplete="username" value={value} onChange={(e) => setValue(e.target.value)} error={error} />
              <Button type="submit" loading={busy} className="w-full">Send reset link</Button>
            </form>
            <p className="mt-qm-6 text-sm"><Link to="/login" className="font-semibold text-qm-primary">Back to log in</Link></p>
          </>
        )}
      </Card>
    </PublicLayout>
  );
};
export default ForgotPasswordPage;
