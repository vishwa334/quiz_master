import React, { useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { useDispatch } from "react-redux";
import PublicLayout from "./public/PublicLayout";
import Card from "../components/ui/Card";
import Button from "../components/ui/Button";
import FormField from "../components/ui/FormField";
import PasswordField from "../components/ui/PasswordField";
import { register, login } from "../actions/authActions";
import * as authConstants from "../constants/authConstants";
import { readReturnTo, returnToQuery } from "../lib/returnTo";

const RegisterPage = () => {
  const [form, setForm] = useState({ firstName: "", lastName: "", username: "", email: "", phoneNumber: "", password: "", confirm: "", joinCode: "", joinAs: "STUDENT", registrationNo: "" });
  const [join, setJoin] = useState(false);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const dispatch = useDispatch();
  const navigate = useNavigate();
  const location = useLocation();
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const submit = (e) => {
    e.preventDefault();
    const next = {};
    if (form.password !== form.confirm) next.confirm = "Passwords do not match";
    if (join && form.joinAs === "STUDENT" && !form.registrationNo.trim()) next.registrationNo = "Students need a registration number";
    if (join && !form.joinCode.trim()) next.joinCode = "Enter the code your college gave you";
    setErrors(next);
    if (Object.keys(next).length) return;
    const user = {
      firstName: form.firstName.trim(),
      lastName: form.lastName.trim(),
      username: form.username.trim(),
      email: form.email.trim(),
      password: form.password,
      phoneNumber: form.phoneNumber.trim(),
    };
    if (join) {
      user.joinCode = form.joinCode.trim().toUpperCase();
      user.joinAs = form.joinAs;
      if (form.joinAs === "STUDENT") user.registrationNo = form.registrationNo.trim();
    }
    setBusy(true);
    register(dispatch, user).then((action) => {
      setBusy(false);
      if (action.type !== authConstants.USER_REGISTER_SUCCESS) return;
      const toLogin = () => navigate(`/login${returnToQuery(readReturnTo(location.search))}`, { state: location.state }); // keeps "continue to ..." (for example becoming a creator)
      // Sign the new account in straight away so the person lands back where they started (one step fewer).
      login(dispatch, user.username, user.password).then((res) => {
        if (res.type !== authConstants.USER_LOGIN_SUCCESS) return toLogin();
        const from = (location.state && location.state.from) || readReturnTo(location.search);
        navigate(from || "/my-exams", { replace: true });
      }).catch(toLogin);
    });
  };

  return (
    <PublicLayout title="Create an account" description="Create your Quiz Master account." narrow>
      <Card>
        <h1 className="text-2xl font-bold">Create your account</h1>
        <form onSubmit={submit} className="mt-qm-6">
          <div className="grid gap-x-qm-4 md:grid-cols-2">
            <FormField label="First name" required value={form.firstName} onChange={set("firstName")} />
            <FormField label="Last name" value={form.lastName} onChange={set("lastName")} />
          </div>
          <FormField label="Email" type="email" required autoComplete="email" hint="Used for sign-in and for notifications." value={form.email} onChange={set("email")} />
          <FormField label="Username" required minLength={3} autoComplete="username" hint="Letters, digits and . _ @ - only" value={form.username} onChange={set("username")} />
          <FormField label="Phone number" type="tel" maxLength={20} value={form.phoneNumber} onChange={set("phoneNumber")} />
          <PasswordField label="Password" required minLength={8} maxLength={72} autoComplete="new-password" hint="8 to 72 characters" value={form.password} onChange={set("password")} />
          <PasswordField label="Confirm password" required autoComplete="new-password" value={form.confirm} onChange={set("confirm")} error={errors.confirm} />

          <fieldset className="mb-qm-4 rounded-qm border border-qm-border p-qm-4">
            <legend className="px-1 text-sm font-semibold">Join a college (optional)</legend>
            <label className="flex items-center gap-2 text-sm">
              <input type="checkbox" checked={join} onChange={(e) => setJoin(e.target.checked)} />
              I have a department code from my college
            </label>
            {join && (
              <div className="mt-qm-4">
                <FormField label="Department join code" required maxLength={12} value={form.joinCode} onChange={set("joinCode")} error={errors.joinCode} hint="Your college approves your request after you sign up." />
                <FormField label="I am joining as" as="select" value={form.joinAs} onChange={set("joinAs")}>
                  <option value="STUDENT">Student</option>
                  <option value="TEACHER">Teacher</option>
                </FormField>
                {form.joinAs === "STUDENT" && (
                  <FormField label="Registration number" required maxLength={50} value={form.registrationNo} onChange={set("registrationNo")} error={errors.registrationNo} />
                )}
              </div>
            )}
          </fieldset>
          <Button type="submit" loading={busy} className="w-full">Create account</Button>
        </form>
        <p className="mt-qm-6 text-sm text-qm-muted-text">Already have an account? <Link to={`/login${returnToQuery(readReturnTo(location.search))}`} state={location.state} className="font-semibold text-qm-primary">Log in</Link></p>
      </Card>
    </PublicLayout>
  );
};

export default RegisterPage;
