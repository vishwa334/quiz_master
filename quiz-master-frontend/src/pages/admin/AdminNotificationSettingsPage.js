import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import FormField from "../../components/ui/FormField";
import LoadingBlock from "../../components/ui/LoadingBlock";
import adminServices from "../../services/adminServices";
import usePageMeta from "../../lib/usePageMeta";

const OFFSET_RE = /^PT(?:\d+H)?(?:\d+M)?$/;
const pretty = (o) => {
  const m = /^PT(?:(\d+)H)?(?:(\d+)M)?$/.exec(o);
  if (!m || (!m[1] && !m[2])) return o;
  return [m[1] && `${m[1]} h`, m[2] && `${m[2]} min`].filter(Boolean).join(" ");
};

/** Parses "PT24H, PT1H" into a list; returns {list} or {error}. Longest first, as the server stores it. */
export const parseOffsets = (text) => {
  const parts = text.split(",").map((s) => s.trim().toUpperCase()).filter(Boolean);
  const bad = parts.find((p) => !OFFSET_RE.test(p) || p === "PT");
  if (bad) return { error: `"${bad}" is not a valid time. Use values like PT24H or PT30M, separated by commas.` };
  return { list: parts };
};

/** Platform admin: verification requirement, exam reminder times and the public contact form switch. */
const AdminNotificationSettingsPage = () => {
  usePageMeta("Notification settings");
  const [form, setForm] = useState(null);
  const [offsets, setOffsets] = useState("");
  const [state, setState] = useState({ loading: true, error: null });
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);

  const apply = (s) => {
    setForm(s);
    setOffsets((s.examReminderOffsets || []).join(", "));
  };
  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      apply(await adminServices.getNotificationSettings());
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load the settings." });
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);

  const save = async (e) => {
    e.preventDefault();
    const parsed = parseOffsets(offsets);
    if (parsed.error) return setError(parsed.error);
    setError("");
    setBusy(true);
    try {
      apply(await adminServices.saveNotificationSettings({ ...form, examReminderOffsets: parsed.list }));
      toast.success("Settings saved", { position: "top-center" });
    } catch (err) {
      const api = err.api || {};
      setError((api.fields && Object.values(api.fields)[0]) || api.message || "Could not save the settings.");
    } finally {
      setBusy(false);
    }
  };

  const shown = form ? parseOffsets(offsets) : { list: [] };
  return (
    <div className="max-w-2xl">
      <PageHeader title="Notification settings" subtitle="Rules for verification, exam reminders and the public contact form." />
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {form && (
          <Card>
            <form onSubmit={save} noValidate aria-label="Notification settings">
              <div className="mb-qm-6 flex items-start gap-qm-3">
                <input id="req-verified" type="checkbox" className="mt-1 h-5 w-5" checked={form.requireVerifiedEmailToAttempt} onChange={(e) => setForm({ ...form, requireVerifiedEmailToAttempt: e.target.checked })} />
                <div>
                  <label htmlFor="req-verified" className="font-semibold">Require a verified email to start a quiz</label>
                  <p className="text-sm text-qm-muted-text">Off: people can start quizzes at once and see a reminder to verify. On: starting a quiz is blocked until the email is verified.</p>
                </div>
              </div>
              <FormField
                label="Exam reminder times"
                value={offsets}
                onChange={(e) => setOffsets(e.target.value)}
                hint={`Time before the exam opens, longest first, separated by commas (PT24H = 24 hours, PT30M = 30 minutes). Leave empty to send no reminders.${shown.list && shown.list.length ? ` Reminders go out ${shown.list.map(pretty).join(" and ")} before.` : ""}`}
              />
              <div className="mb-qm-6 flex items-start gap-qm-3">
                <input id="contact-on" type="checkbox" className="mt-1 h-5 w-5" checked={form.contactFormEnabled} onChange={(e) => setForm({ ...form, contactFormEnabled: e.target.checked })} />
                <div>
                  <label htmlFor="contact-on" className="font-semibold">Contact form on the public Contact page</label>
                  <p className="text-sm text-qm-muted-text">Off: the form is hidden and the server refuses new messages.</p>
                </div>
              </div>
              {error && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{error}</p>}
              <Button type="submit" loading={busy}>Save settings</Button>
            </form>
          </Card>
        )}
      </LoadingBlock>
    </div>
  );
};
export default AdminNotificationSettingsPage;
