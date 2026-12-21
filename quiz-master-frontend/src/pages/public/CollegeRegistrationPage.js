import React, { useState } from "react";
import PublicLayout from "./PublicLayout";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import PasswordField from "../../components/ui/PasswordField";
import { ContentImage, PageIntro } from "./parts";
import { ILLUSTRATIONS } from "../../assets/illustrations";
import useSiteContent, { visibleSection } from "../../content/useSiteContent";
import accountServices, { readApiError } from "../../services/accountServices";

const EMPTY = { collegeName: "", contactEmail: "", contactPhone: "", address: "", firstName: "", lastName: "", email: "", username: "", password: "", confirm: "" };

/** Maps backend field paths ("applicant.email", "contactEmail") onto this form's field names. */
const fieldErrors = (fields) => {
  const out = {};
  Object.entries(fields || {}).forEach(([path, msg]) => {
    out[path.split(".").pop()] = msg;
  });
  return out;
};

export const CollegeRegistrationView = ({ intro }) => {
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState("");
  const [busy, setBusy] = useState(false);
  const [done, setDone] = useState(null);
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const submit = async (e) => {
    e.preventDefault();
    setFormError("");
    if (form.password !== form.confirm) {
      setErrors({ confirm: "Passwords do not match" });
      return;
    }
    setErrors({});
    setBusy(true);
    try {
      const res = await accountServices.applyCollege({
        collegeName: form.collegeName.trim(),
        contactEmail: form.contactEmail.trim(),
        contactPhone: form.contactPhone.trim(),
        address: form.address.trim(),
        applicant: { firstName: form.firstName.trim(), lastName: form.lastName.trim(), email: form.email.trim(), username: form.username.trim(), password: form.password },
      });
      setDone(res);
    } catch (err) {
      const { message, fields, status } = readApiError(err, "We could not submit your application. Please try again.");
      setErrors(fieldErrors(fields));
      setFormError(status === 409 ? `${message} Try a different email or username, or sign in if you already have an account.` : message);
    } finally {
      setBusy(false);
    }
  };

  if (done) {
    return (
      <div className="mx-auto max-w-2xl px-qm-4 py-qm-12">
        <Card role="status" className="text-center">
          <h1 className="text-3xl font-bold text-qm-success-700">Application received</h1>
          <p className="mt-qm-3 whitespace-pre-line">{intro.successMessage || "Application received. Status: APPLIED."}</p>
          <p className="mt-2 text-sm text-qm-muted-text">Status: {done.status || "APPLIED"}</p>
          <div className="mt-qm-6 flex justify-center gap-qm-3">
            <Button to="/login">Sign in</Button>
            <Button to="/" variant="secondary">Back to home</Button>
          </div>
        </Card>
      </div>
    );
  }

  return (
    <>
      <PageIntro title={intro.title} intro={intro.intro} />
      <div className="mx-auto max-w-3xl px-qm-4 pb-qm-8">
        <ContentImage storageKey={intro.image} fallback={ILLUSTRATIONS.collegeRegistration} className="mx-auto mt-qm-6 w-full max-w-md rounded-qm shadow-qm-sm" />
        {intro.notice && <p role="note" className="mt-qm-4 whitespace-pre-line rounded-qm bg-indigo-50 px-qm-4 py-qm-3 text-indigo-900">{intro.notice}</p>}
        <form onSubmit={submit} className="mt-qm-6" noValidate={false}>
          <Card>
            <h2 className="mb-qm-4 text-xl font-bold">About the college</h2>
            <FormField label="College name" required maxLength={200} value={form.collegeName} onChange={set("collegeName")} error={errors.collegeName} />
            <div className="grid gap-x-qm-4 md:grid-cols-2">
              <FormField label="College contact email" type="email" required value={form.contactEmail} onChange={set("contactEmail")} error={errors.contactEmail} />
              <FormField label="College contact phone" type="tel" maxLength={20} value={form.contactPhone} onChange={set("contactPhone")} error={errors.contactPhone} />
            </div>
            <FormField label="Address" as="textarea" rows={3} maxLength={500} value={form.address} onChange={set("address")} error={errors.address} />
          </Card>
          <Card className="mt-qm-4">
            <h2 className="mb-qm-4 text-xl font-bold">Your account (college administrator)</h2>
            <div className="grid gap-x-qm-4 md:grid-cols-2">
              <FormField label="First name" required value={form.firstName} onChange={set("firstName")} error={errors.firstName} />
              <FormField label="Last name" value={form.lastName} onChange={set("lastName")} error={errors.lastName} />
              <FormField label="Your email" type="email" required value={form.email} onChange={set("email")} error={errors.email} />
              <FormField label="Username" required minLength={3} autoComplete="username" hint="Letters, digits and . _ @ - only" value={form.username} onChange={set("username")} error={errors.username} />
              <PasswordField label="Password" required minLength={8} maxLength={72} autoComplete="new-password" hint="8 to 72 characters" value={form.password} onChange={set("password")} error={errors.password} />
              <PasswordField label="Confirm password" required autoComplete="new-password" value={form.confirm} onChange={set("confirm")} error={errors.confirm} />
            </div>
          </Card>
          {formError && <p role="alert" className="mt-qm-4 rounded-qm bg-red-50 px-qm-4 py-qm-3 font-semibold text-red-900">{formError}</p>}
          <div className="mt-qm-6"><Button type="submit" size="lg" loading={busy}>Submit application</Button></div>
        </form>
      </div>
    </>
  );
};

const CollegeRegistrationPage = ({ sections: override }) => {
  const { sections } = useSiteContent("college_registration", override);
  const intro = visibleSection(sections, "intro") || { title: "Register your college" };
  return (
    <PublicLayout title={intro.title} description={intro.intro}>
      <CollegeRegistrationView intro={intro} />
    </PublicLayout>
  );
};
export default CollegeRegistrationPage;
