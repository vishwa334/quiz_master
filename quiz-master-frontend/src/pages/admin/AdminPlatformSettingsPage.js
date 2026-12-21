import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import LoadingBlock from "../../components/ui/LoadingBlock";
import adminServices from "../../services/adminServices";
import { apiMessage, offsetsToText, textToOffsets } from "../../lib/reportRules";
import usePageMeta from "../../lib/usePageMeta";

const Toggle = ({ label, hint, checked, onChange }) => (
  <label className="mb-qm-4 flex items-start gap-3">
    <input type="checkbox" className="mt-1 h-4 w-4" checked={!!checked} onChange={(e) => onChange(e.target.checked)} />
    <span><span className="block font-semibold">{label}</span><span className="text-sm text-qm-muted-text">{hint}</span></span>
  </label>
);

const toForm = (s) => ({ ...s, examReminderText: offsetsToText(s.examReminderOffsets) });

/** Platform admin: every platform setting on one screen (emails, commission, exam rules, learning rules, home page). */
const AdminPlatformSettingsPage = () => {
  usePageMeta("Platform settings");
  const [form, setForm] = useState(null);
  const [loadError, setLoadError] = useState(null);
  const [errors, setErrors] = useState({});
  const [formError, setFormError] = useState(null);
  const [saving, setSaving] = useState(false);
  const [tick, setTick] = useState(0);

  useEffect(() => {
    let live = true;
    setLoadError(null);
    adminServices.getPlatformSettings().then((s) => live && setForm(toForm(s))).catch((e) => live && setLoadError(apiMessage(e, "Could not load the settings.")));
    return () => { live = false; };
  }, [tick]);

  const set = (patch) => { setForm((f) => ({ ...f, ...patch })); setErrors({}); setFormError(null); };
  const num = (v) => (v === "" ? "" : Number(v));

  const save = async (e) => {
    e.preventDefault();
    const found = {};
    const commission = Number(form.commissionDefaultPercent);
    if (form.commissionDefaultPercent === "" || form.commissionDefaultPercent === null || Number.isNaN(commission) || commission < 0 || commission > 100) found.commissionDefaultPercent = "Enter a percentage from 0 to 100.";
    if (!(form.learningNoteMaxMb >= 1 && form.learningNoteMaxMb <= 100)) found.learningNoteMaxMb = "Enter a size from 1 to 100 MB.";
    if (!(form.collegeMediaQuotaMb >= 1)) found.collegeMediaQuotaMb = "Enter a quota of at least 1 MB.";
    if (form.senderAddress && !/^\S+@\S+\.\S+$/.test(form.senderAddress.trim())) found.senderAddress = "Enter a valid email address, or leave it blank.";
    const offsets = textToOffsets(form.examReminderText);
    if (offsets === null) found.examReminderOffsets = "Use hours separated by commas, for example 24, 1 (or 30m for minutes).";
    setErrors(found);
    if (Object.keys(found).length) return;
    const { examReminderText, ...rest } = form;
    setSaving(true);
    setFormError(null);
    try {
      setForm(toForm(await adminServices.savePlatformSettings({ ...rest, examReminderOffsets: offsets })));
      toast.success("Platform settings saved.", { position: "top-center" });
    } catch (err) {
      setErrors((err.api && err.api.fields) || {});
      setFormError(apiMessage(err, "Could not save the settings."));
    } finally {
      setSaving(false);
    }
  };

  return (
    <div>
      <PageHeader title="Platform settings" subtitle="Rules that apply to the whole platform. Every change is recorded in the audit log." />
      <LoadingBlock loading={!form && !loadError} error={loadError} onRetry={() => setTick((t) => t + 1)}>
        {form && (
          <form onSubmit={save} noValidate aria-label="Platform settings" className="grid max-w-3xl gap-qm-6">
            <Card>
              <h2 className="mb-qm-3 text-lg font-bold">Emails</h2>
              <FormField label="Sender name" maxLength={100} value={form.senderName || ""} error={errors.senderName} onChange={(e) => set({ senderName: e.target.value })} hint="Leave blank to use the standard sender." />
              <FormField label="Sender email address" type="email" maxLength={255} value={form.senderAddress || ""} error={errors.senderAddress} onChange={(e) => set({ senderAddress: e.target.value })} />
              <FormField label="Exam reminders (hours before the exam)" value={form.examReminderText} error={errors.examReminderOffsets} onChange={(e) => set({ examReminderText: e.target.value })} hint="For example 24, 1 sends a reminder one day and one hour before." />
              <Toggle label="Contact form on the public site" hint="Off: visitors cannot send messages from the Contact page." checked={form.contactFormEnabled} onChange={(v) => set({ contactFormEnabled: v })} />
            </Card>
            <Card>
              <h2 className="mb-qm-3 text-lg font-bold">Payments and exams</h2>
              <FormField label="Platform commission on paid quizzes (%)" type="number" min="0" max="100" step="0.01" value={form.commissionDefaultPercent ?? ""} error={errors.commissionDefaultPercent} onChange={(e) => set({ commissionDefaultPercent: e.target.value })} hint="The platform's share of each paid quiz sale. Creators with their own rate keep it." />
              <Toggle label="Require a verified email before taking an exam" hint="Off: people can attempt exams before they verify their email." checked={form.requireVerifiedEmailToAttempt} onChange={(v) => set({ requireVerifiedEmailToAttempt: v })} />
            </Card>
            <Card>
              <h2 className="mb-qm-3 text-lg font-bold">Learning content</h2>
              <Toggle label="Review public creator content before it goes live" hint="Edits to live public content then wait for your approval too." checked={form.requireReviewForPublic} onChange={(v) => set({ requireReviewForPublic: v })} />
              <Toggle label="Require login to download PDF notes" hint="Off: public notes can be downloaded by visitors who are not logged in." checked={form.requireLoginForNoteDownload} onChange={(v) => set({ requireLoginForNoteDownload: v })} />
              <FormField label="Largest PDF note (MB)" type="number" min="1" max="100" value={form.learningNoteMaxMb ?? ""} error={errors.learningNoteMaxMb} onChange={(e) => set({ learningNoteMaxMb: num(e.target.value) })} />
              <FormField label="College image storage (MB per college)" type="number" min="1" value={form.collegeMediaQuotaMb ?? ""} error={errors.collegeMediaQuotaMb} onChange={(e) => set({ collegeMediaQuotaMb: num(e.target.value) })} />
              <Toggle label="Show learning rows on the home page" hint="Off: the Latest tutorials, Latest blogs and Popular notes rows are hidden from the home page." checked={form.homeLearningRowsVisible} onChange={(v) => set({ homeLearningRowsVisible: v })} />
            </Card>
            {formError && <p role="alert" className="font-semibold text-qm-danger">{formError}</p>}
            <div><Button type="submit" loading={saving}>Save settings</Button></div>
          </form>
        )}
      </LoadingBlock>
    </div>
  );
};
export default AdminPlatformSettingsPage;
