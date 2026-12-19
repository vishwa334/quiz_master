import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import learningServices from "../../services/learningServices";
import usePageMeta from "../../lib/usePageMeta";
import { learningMessage } from "../../lib/learningRules";

/** Platform admin: learning rules (review of public content, login for note downloads, PDF size, college image quota). */
const AdminLearningSettingsPage = () => {
  usePageMeta("Learning settings");
  const [form, setForm] = useState(null);
  const [errors, setErrors] = useState({});
  const [error, setError] = useState(null);
  const [saving, setSaving] = useState(false);

  useEffect(() => {
    let live = true;
    learningServices.getSettings().then((s) => live && setForm(s)).catch((e) => live && setError(learningMessage(e, "Could not load the settings.")));
    return () => { live = false; };
  }, []);

  const set = (patch) => { setForm((f) => ({ ...f, ...patch })); setErrors({}); };
  const num = (v) => (v === "" ? "" : Number(v));
  const save = async (e) => {
    e.preventDefault();
    const found = {};
    if (!(form.learningNoteMaxMb >= 1 && form.learningNoteMaxMb <= 100)) found.learningNoteMaxMb = "Enter a size from 1 to 100 MB.";
    if (!(form.collegeMediaQuotaMb >= 1)) found.collegeMediaQuotaMb = "Enter a quota of at least 1 MB.";
    setErrors(found);
    if (Object.keys(found).length) return;
    setSaving(true);
    setError(null);
    try {
      setForm(await learningServices.saveSettings(form));
      toast.success("Learning settings saved.", { position: "top-center" });
    } catch (err) {
      setErrors((err.api && err.api.fields) || {});
      setError(learningMessage(err));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div>
      <PageHeader title="Learning settings" subtitle="Rules for tutorials, blogs and PDF notes." actions={<Button variant="secondary" to="/admin/learning">All learning content</Button>} />
      {!form && !error && <p role="status" className="text-qm-muted-text">Loading...</p>}
      {error && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{error}</p>}
      {form && (
        <Card className="max-w-2xl">
          <form onSubmit={save} noValidate aria-label="Learning settings">
            <label className="mb-qm-4 flex items-start gap-3">
              <input type="checkbox" className="mt-1 h-4 w-4" checked={!!form.requireReviewForPublic} onChange={(e) => set({ requireReviewForPublic: e.target.checked })} />
              <span><span className="block font-semibold">Review public creator content before it goes live</span><span className="text-sm text-qm-muted-text">Edits to live public content then wait for your approval too.</span></span>
            </label>
            <label className="mb-qm-4 flex items-start gap-3">
              <input type="checkbox" className="mt-1 h-4 w-4" checked={!!form.requireLoginForNoteDownload} onChange={(e) => set({ requireLoginForNoteDownload: e.target.checked })} />
              <span><span className="block font-semibold">Require login to download PDF notes</span><span className="text-sm text-qm-muted-text">Off: public notes can be downloaded by visitors who are not logged in.</span></span>
            </label>
            <FormField label="Largest PDF note (MB)" type="number" min="1" max="100" value={form.learningNoteMaxMb} error={errors.learningNoteMaxMb} onChange={(e) => set({ learningNoteMaxMb: num(e.target.value) })} />
            <FormField label="College image storage (MB per college)" type="number" min="1" value={form.collegeMediaQuotaMb} error={errors.collegeMediaQuotaMb} onChange={(e) => set({ collegeMediaQuotaMb: num(e.target.value) })} hint="Images that college admins and teachers upload for questions and learning content." />
            <Button type="submit" loading={saving}>Save settings</Button>
          </form>
        </Card>
      )}
    </div>
  );
};
export default AdminLearningSettingsPage;
