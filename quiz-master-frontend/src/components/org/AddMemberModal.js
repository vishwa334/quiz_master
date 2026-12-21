import React, { useEffect, useState } from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import FormField from "../ui/FormField";
import DepartmentPicker from "./DepartmentPicker";
import orgServices from "../../services/orgServices";
import { ROLE_OPTIONS, validateDepartments } from "../../lib/memberRules";

const EMPTY = { firstName: "", lastName: "", email: "", username: "", role: "STUDENT", departmentIds: [], registrationNo: "" };

/**
 * College admin adds a person. Student: exactly one department + registration number; teacher: one or more.
 * onCreated(response) receives {member, temporaryPassword?}; the parent decides what to do with the password.
 */
const AddMemberModal = ({ open, departments, onClose, onCreated }) => {
  const [form, setForm] = useState(EMPTY);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);
  useEffect(() => {
    if (open) {
      setForm(EMPTY);
      setErrors({});
    }
  }, [open]);
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    const deptError = validateDepartments(form.role, form.departmentIds);
    if (deptError) next.departmentIds = deptError;
    if (form.role === "STUDENT" && !form.registrationNo.trim()) next.registrationNo = "Registration number is required for a student.";
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      const res = await orgServices.createMember({
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim() || null,
        email: form.email.trim(),
        username: form.username.trim() || null,
        role: form.role,
        departmentIds: form.departmentIds,
        registrationNo: form.role === "STUDENT" ? form.registrationNo.trim() : null,
      });
      onCreated(res);
    } catch (err) {
      const api = err.api || { message: "Could not add the person.", fields: {} };
      setErrors({ ...api.fields, form: Object.keys(api.fields).length ? null : api.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal open={open} title="Add a person" onClose={onClose} labelledBy="qm-add-member-title">
      <form onSubmit={submit} noValidate aria-label="Add a person">
        <FormField as="select" label="Role" required value={form.role} onChange={(e) => setForm((f) => ({ ...f, role: e.target.value, departmentIds: [] }))}>
          {ROLE_OPTIONS.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
        </FormField>
        <div className="grid gap-x-qm-4 sm:grid-cols-2">
          <FormField label="First name" required maxLength={100} value={form.firstName} onChange={set("firstName")} error={errors.firstName} />
          <FormField label="Last name" maxLength={100} value={form.lastName} onChange={set("lastName")} error={errors.lastName} />
        </div>
        <FormField label="Email" type="email" required maxLength={255} value={form.email} onChange={set("email")} error={errors.email} hint="If this email already has an account, that account joins this college and no password is created." />
        <FormField label="Username" minLength={3} maxLength={100} value={form.username} onChange={set("username")} error={errors.username} hint="Needed for a new account. Letters, digits and . _ @ - only." />
        <DepartmentPicker role={form.role} departments={departments} value={form.departmentIds} onChange={(ids) => setForm((f) => ({ ...f, departmentIds: ids }))} error={errors.departmentIds} />
        {form.role === "STUDENT" && (
          <FormField label="Registration number" required maxLength={50} value={form.registrationNo} onChange={set("registrationNo")} error={errors.registrationNo} hint="Must be unique in this college." />
        )}
        {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
        <div className="flex justify-end gap-qm-2">
          <Button variant="ghost" onClick={onClose}>Cancel</Button>
          <Button type="submit" loading={busy}>Add person</Button>
        </div>
      </form>
    </Modal>
  );
};
export default AddMemberModal;
