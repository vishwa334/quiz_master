import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import FormField from "../ui/FormField";
import orgServices from "../../services/orgServices";

/**
 * College admin edits a person's details. The server says which user fields are locked (the account is shared with
 * other colleges, or is a platform admin account); those are shown read-only with a notice, the registration number
 * stays editable. Server field errors (duplicate email / registration number) appear under the field.
 */
const EditMemberModal = ({ member, onClose, onSaved }) => {
  const [form, setForm] = useState(null);
  const [locked, setLocked] = useState([]);
  const [errors, setErrors] = useState({});
  const [loading, setLoading] = useState(false);
  const [busy, setBusy] = useState(false);
  const id = member && member.membershipId;

  useEffect(() => {
    if (!id) return undefined;
    let live = true;
    setForm(null);
    setLocked([]);
    setErrors({});
    setLoading(true);
    orgServices.getMember(id)
      .then((d) => {
        if (!live) return;
        const m = d.member;
        setForm({ firstName: m.firstName || "", lastName: m.lastName || "", email: m.email || "", phone: d.phone || "", registrationNo: m.registrationNo || "" });
        setLocked(d.lockedFields || []);
      })
      .catch((e) => live && setErrors({ form: (e.api && e.api.message) || "Could not load the details." }))
      .finally(() => live && setLoading(false));
    return () => { live = false; };
  }, [id]);

  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));
  const isLocked = (k) => locked.includes(k);
  const student = member && member.role === "STUDENT";

  const submit = async (e) => {
    e.preventDefault();
    const next = {};
    if (!form.firstName.trim()) next.firstName = "First name is required.";
    if (!form.email.trim()) next.email = "Email is required.";
    if (student && !form.registrationNo.trim()) next.registrationNo = "Registration number is required for a student.";
    setErrors(next);
    if (Object.keys(next).length) return;
    setBusy(true);
    try {
      const res = await orgServices.updateMember(id, {
        firstName: form.firstName.trim(),
        lastName: form.lastName.trim() || null,
        email: form.email.trim(),
        phone: form.phone.trim() || null,
        registrationNo: student ? form.registrationNo.trim() : null,
      });
      toast.success("Details saved", { position: "top-center" });
      onSaved(res.member);
    } catch (err) {
      const api = err.api || { message: "Could not save the details.", fields: {}, data: {} };
      const fields = { ...(api.fields || {}), ...(api.data || {}) };
      setErrors({ ...fields, form: Object.keys(fields).length ? null : api.message });
    } finally {
      setBusy(false);
    }
  };

  const name = member ? [member.firstName, member.lastName].filter(Boolean).join(" ") || member.username : "";
  return (
    <Modal open={!!member} title={`Edit details of ${name}`} onClose={onClose} labelledBy="qm-edit-member-title">
      {loading && <p role="status">Loading...</p>}
      {errors.form && !form && <p role="alert" className="font-semibold text-qm-danger">{errors.form}</p>}
      {form && (
        <form onSubmit={submit} noValidate aria-label="Edit details">
          {locked.length > 0 && (
            <p role="note" className="mb-qm-4 rounded-qm border border-qm-primary bg-qm-surface p-qm-3 text-sm">
              This person's account is also used outside this college, so their name, email and phone cannot be changed here.
              You can still change the registration number.
            </p>
          )}
          <div className="grid gap-x-qm-4 sm:grid-cols-2">
            <FormField label="First name" required maxLength={100} value={form.firstName} onChange={set("firstName")} disabled={isLocked("firstName")} error={errors.firstName} />
            <FormField label="Last name" maxLength={100} value={form.lastName} onChange={set("lastName")} disabled={isLocked("lastName")} error={errors.lastName} />
          </div>
          <FormField label="Email" type="email" required maxLength={255} value={form.email} onChange={set("email")} disabled={isLocked("email")} error={errors.email} />
          <FormField label="Phone" maxLength={20} value={form.phone} onChange={set("phone")} disabled={isLocked("phone")} error={errors.phone} />
          {student && (
            <FormField label="Registration number" required maxLength={50} value={form.registrationNo} onChange={set("registrationNo")} error={errors.registrationNo} hint="Must be unique in this college." />
          )}
          {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
          <div className="flex justify-end gap-qm-2">
            <Button variant="ghost" onClick={onClose}>Cancel</Button>
            <Button type="submit" loading={busy}>Save details</Button>
          </div>
        </form>
      )}
    </Modal>
  );
};
export default EditMemberModal;
