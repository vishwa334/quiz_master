import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import StatusBadge from "../../components/ui/StatusBadge";
import LoadingBlock from "../../components/ui/LoadingBlock";
import ImageUploader from "../../components/ui/ImageUploader";
import orgServices from "../../services/orgServices";
import resultServices from "../../services/resultServices";
import { fmtDate } from "../../lib/format";
import usePageMeta from "../../lib/usePageMeta";

const Row = ({ label, children }) => (
  <div className="grid gap-1 py-qm-2 sm:grid-cols-3">
    <dt className="text-sm font-semibold text-qm-muted-text">{label}</dt>
    <dd className="sm:col-span-2">{children || "-"}</dd>
  </div>
);

/** College profile: view, and edit (college admin only; the route is guarded). */
const CollegeProfilePage = () => {
  usePageMeta("College profile");
  const [college, setCollege] = useState(null);
  const [state, setState] = useState({ loading: true, error: null });
  const [form, setForm] = useState(null);
  const [errors, setErrors] = useState({});
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      setCollege(await orgServices.getProfile());
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load the college profile." });
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);

  const edit = () => {
    setForm({ name: college.name || "", contactEmail: college.contactEmail || "", contactPhone: college.contactPhone || "", address: college.address || "" });
    setErrors({});
  };
  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));

  const save = async (e) => {
    e.preventDefault();
    if (!form.name.trim()) return setErrors({ name: "Enter the college name." });
    setBusy(true);
    setErrors({});
    try {
      const updated = await orgServices.updateProfile({
        name: form.name.trim(), contactEmail: form.contactEmail.trim() || null, contactPhone: form.contactPhone.trim() || null, address: form.address.trim() || null,
      });
      setCollege(updated);
      setForm(null);
      toast.success("College profile saved", { position: "top-center" });
    } catch (err) {
      const api = err.api || { message: "Could not save.", fields: {} };
      setErrors({ ...api.fields, form: Object.keys(api.fields).length ? null : api.message });
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="max-w-3xl">
      <PageHeader title="College profile" actions={college && !form && <Button onClick={edit}>Edit profile</Button>} />
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {college && !form && (
          <Card>
            <h2 className="mb-qm-3 text-lg font-bold">College logo</h2>
            <ImageUploader
              label="Logo"
              round={false}
              imageUrl={college.logoUrl}
              fallback={<span role="img" aria-label="Quiz Master logo (used until you upload your own)" className="flex h-full w-full items-center justify-center bg-qm-primary font-heading text-2xl font-bold text-white">QM</span>}
              onUpload={resultServices.setLogo}
              onRemove={resultServices.removeLogo}
              onChange={(url) => setCollege((c) => ({ ...c, logoUrl: url || null }))}
            />
            <p className="mb-qm-4 mt-qm-2 text-sm text-qm-muted-text">The logo appears on your students' result cards and certificates. Without one, the Quiz Master logo is used.</p>
            <dl className="divide-y divide-qm-border">
              <Row label="College name">{college.name}</Row>
              <Row label="Status"><StatusBadge status={college.status} /></Row>
              <Row label="Contact email">{college.contactEmail}</Row>
              <Row label="Contact phone">{college.contactPhone}</Row>
              <Row label="Address">{college.address}</Row>
              <Row label="Created">{fmtDate(college.createdAt)}</Row>
            </dl>
          </Card>
        )}
        {college && form && (
          <Card>
            <form onSubmit={save} noValidate aria-label="Edit college profile">
              <FormField label="College name" required maxLength={200} value={form.name} onChange={set("name")} error={errors.name} />
              <FormField label="Contact email" type="email" maxLength={255} value={form.contactEmail} onChange={set("contactEmail")} error={errors.contactEmail} />
              <FormField label="Contact phone" maxLength={20} value={form.contactPhone} onChange={set("contactPhone")} error={errors.contactPhone} />
              <FormField label="Address" as="textarea" rows={3} maxLength={500} value={form.address} onChange={set("address")} error={errors.address} />
              {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
              <div className="flex gap-qm-2">
                <Button type="submit" loading={busy}>Save profile</Button>
                <Button variant="ghost" onClick={() => setForm(null)}>Cancel</Button>
              </div>
            </form>
          </Card>
        )}
      </LoadingBlock>
    </div>
  );
};
export default CollegeProfilePage;
