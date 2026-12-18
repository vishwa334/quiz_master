import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import PageHeader from "../../../components/ui/PageHeader";
import Card from "../../../components/ui/Card";
import Button from "../../../components/ui/Button";
import FormField from "../../../components/ui/FormField";
import TempPasswordModal from "../../../components/ui/TempPasswordModal";
import adminServices from "../../../services/adminServices";
import { toast } from "react-toastify";
import usePageMeta from "../../../lib/usePageMeta";

const EMPTY = { name: "", contactEmail: "", contactPhone: "", address: "", firstName: "", lastName: "", email: "", username: "" };

/** Platform admin creates a college directly (ACTIVE) with its first college admin. */
const CreateCollegePage = () => {
  usePageMeta("Create college");
  const navigate = useNavigate();
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  const [created, setCreated] = useState(null); // { id, username, password }
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const submit = async (e) => {
    e.preventDefault();
    setBusy(true);
    setErrors({});
    try {
      const res = await adminServices.createCollege({
        name: form.name.trim(),
        contactEmail: form.contactEmail.trim() || null,
        contactPhone: form.contactPhone.trim() || null,
        address: form.address.trim() || null,
        collegeAdmin: { firstName: form.firstName.trim(), lastName: form.lastName.trim() || null, email: form.email.trim(), username: form.username.trim() },
      });
      const id = res.organisation.id;
      if (res.temporaryPassword) {
        setCreated({ id, username: res.collegeAdmin && res.collegeAdmin.username, password: res.temporaryPassword });
      } else {
        toast.success("College created. The existing user was added as college admin.", { position: "top-center" });
        navigate(`/admin/colleges/${id}`);
      }
    } catch (err) {
      const api = err.api || { message: "Could not create the college.", fields: {} };
      setErrors({ ...api.fields, form: Object.keys(api.fields).length ? "Please fix the highlighted fields." : api.message });
    } finally {
      setBusy(false);
    }
  };

  const closePassword = () => {
    const id = created.id;
    setCreated(null); // the password is gone from memory once the window is closed
    toast.success("College created", { position: "top-center" });
    navigate(`/admin/colleges/${id}`);
  };

  const f = (key, apiKey) => errors[apiKey || key];
  return (
    <div className="mx-auto max-w-3xl">
      <PageHeader title="Create college" subtitle="The college is active at once. Its first admin gets a temporary password." />
      <form onSubmit={submit} noValidate>
        <Card className="mb-qm-4">
          <h2 className="mb-qm-4 text-lg font-bold">College</h2>
          <FormField label="College name" required maxLength={200} value={form.name} onChange={set("name")} error={f("name")} />
          <div className="grid gap-x-qm-4 md:grid-cols-2">
            <FormField label="Contact email" type="email" maxLength={255} value={form.contactEmail} onChange={set("contactEmail")} error={f("contactEmail")} />
            <FormField label="Contact phone" maxLength={20} value={form.contactPhone} onChange={set("contactPhone")} error={f("contactPhone")} />
          </div>
          <FormField label="Address" as="textarea" rows={2} maxLength={500} value={form.address} onChange={set("address")} error={f("address")} />
        </Card>
        <Card className="mb-qm-4">
          <h2 className="mb-qm-4 text-lg font-bold">College admin</h2>
          <div className="grid gap-x-qm-4 md:grid-cols-2">
            <FormField label="First name" required maxLength={100} value={form.firstName} onChange={set("firstName")} error={f("firstName", "collegeAdmin.firstName")} />
            <FormField label="Last name" maxLength={100} value={form.lastName} onChange={set("lastName")} error={f("lastName", "collegeAdmin.lastName")} />
            <FormField label="Email" type="email" required maxLength={255} value={form.email} onChange={set("email")} error={f("email", "collegeAdmin.email")} hint="If this email already has an account, that account is made college admin and no password is created." />
            <FormField label="Username" required minLength={3} maxLength={100} value={form.username} onChange={set("username")} error={f("username", "collegeAdmin.username")} hint="Letters, digits and . _ @ - only" />
          </div>
        </Card>
        {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
        <div className="flex gap-qm-2">
          <Button type="submit" loading={busy}>Create college</Button>
          <Button variant="ghost" to="/admin/colleges">Cancel</Button>
        </div>
      </form>
      <TempPasswordModal open={!!created} username={created && created.username} password={created ? created.password : ""} onClose={closePassword} />
    </div>
  );
};
export default CreateCollegePage;
