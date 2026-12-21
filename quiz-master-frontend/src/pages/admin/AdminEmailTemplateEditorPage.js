import React, { useCallback, useEffect, useRef, useState } from "react";
import { Link, useParams } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import FormField from "../../components/ui/FormField";
import ConfirmModal from "../../components/ui/ConfirmModal";
import LoadingBlock from "../../components/ui/LoadingBlock";
import CollectionView from "../../components/ui/CollectionView";
import adminServices from "../../services/adminServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDateTime } from "../../lib/format";

const ACTION_LABEL = { SAVE: "Saved", RESET: "Reset to built-in", CREATE: "Created" };

/** Platform admin: edit one email template (subject, HTML, text) with a live preview, history and reset to the built-in text. */
const AdminEmailTemplateEditorPage = () => {
  const { key } = useParams();
  usePageMeta("Edit email template");
  const [tpl, setTpl] = useState(null);
  const [state, setState] = useState({ loading: true, error: null });
  const [form, setForm] = useState({ subject: "", html: "", text: "" });
  const [errors, setErrors] = useState({});
  const [stale, setStale] = useState(false);
  const [busy, setBusy] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);
  const [preview, setPreview] = useState(null);
  const [previewError, setPreviewError] = useState("");
  const ticket = useRef(0);

  const apply = (t) => {
    setTpl(t);
    setForm({ subject: t.subject || "", html: t.html || "", text: t.text || "" });
    setErrors({});
    setStale(false);
  };

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      apply(await adminServices.getEmailTemplate(key));
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load the template." });
    }
  }, [key]);
  useEffect(() => {
    load();
  }, [load]);

  const set = (k) => (e) => setForm((f) => ({ ...f, [k]: e.target.value }));
  const dirty = !!tpl && (form.subject !== (tpl.subject || "") || form.html !== (tpl.html || "") || form.text !== (tpl.text || ""));

  // Live preview: the server renders the unsaved text with sample data (placeholders, layout); shown in a sandboxed frame.
  const debounced = useDebounced(form, 600);
  useEffect(() => {
    if (!tpl) return;
    const mine = ++ticket.current;
    adminServices
      .previewEmailTemplate(key, debounced)
      .then((p) => {
        if (mine !== ticket.current) return;
        setPreview(p);
        setPreviewError("");
      })
      .catch((e) => {
        if (mine !== ticket.current) return;
        setPreviewError((e.api && (e.api.fields && Object.values(e.api.fields)[0])) || (e.api && e.api.message) || "Could not build the preview.");
      });
  }, [debounced, key, tpl]);

  const history = useCursorList((p) => adminServices.listEmailTemplateHistory(key, p), {}, { limit: 10 });

  const save = async () => {
    setBusy(true);
    setErrors({});
    try {
      const saved = await adminServices.saveEmailTemplate(key, { ...form, version: tpl.version });
      apply(saved);
      history.reload();
      toast.success("Template saved", { position: "top-center" });
    } catch (e) {
      const api = e.api || {};
      if (api.code === "STALE_TEMPLATE") setStale(true);
      else setErrors({ ...(api.fields || {}), form: api.fields && Object.keys(api.fields).length ? null : api.message || "Could not save the template." });
    } finally {
      setBusy(false);
    }
  };

  const reset = async () => {
    setBusy(true);
    try {
      apply(await adminServices.resetEmailTemplate(key));
      history.reload();
      toast.success("Template reset to the built-in text", { position: "top-center" });
      setConfirmReset(false);
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not reset the template.", { position: "top-center" });
      setConfirmReset(false);
    } finally {
      setBusy(false);
    }
  };

  const columns = [
    { key: "version", header: "Version", render: (h) => <span className="font-semibold">v{h.version}</span> },
    { key: "action", header: "Change", render: (h) => ACTION_LABEL[h.action] || h.action },
    { key: "subject", header: "Subject", render: (h) => h.subject },
    { key: "when", header: "When", render: (h) => fmtDateTime(h.changedAt) },
    {
      key: "actions", header: "Use",
      render: (h) => <Button size="sm" variant="secondary" aria-label={`Load version ${h.version} into the editor`} onClick={() => { setForm({ subject: h.subject || "", html: h.html || "", text: h.text || "" }); toast.info("Loaded into the editor. Save to keep it.", { position: "top-center" }); }}>Load</Button>,
    },
  ];

  return (
    <div>
      <PageHeader
        title={tpl ? tpl.label : "Email template"}
        subtitle={tpl ? tpl.description : undefined}
        actions={<Button variant="ghost" to="/admin/email-templates">All templates</Button>}
      />
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {tpl && (
          <>
            <div className="mb-qm-4 flex flex-wrap items-center gap-qm-2">
              <Badge tone={tpl.customised ? "primary" : "neutral"}>{tpl.customised ? `Customised (v${tpl.version})` : "Built-in text"}</Badge>
              {tpl.critical && <Badge tone="warning">Always sent</Badge>}
            </div>
            {stale && (
              <div role="alert" className="mb-qm-4 rounded-qm border border-amber-300 bg-amber-50 p-qm-4 text-amber-900">
                <p className="font-semibold">This template was changed by someone else since you opened it. Your edits were not saved.</p>
                <Button size="sm" variant="secondary" className="mt-qm-2" onClick={load}>Reload the latest version</Button>
              </div>
            )}
            <div className="grid gap-qm-6 lg:grid-cols-2">
              <Card>
                <h2 className="mb-qm-3 text-lg font-bold">Edit</h2>
                <FormField label="Subject" required maxLength={300} value={form.subject} onChange={set("subject")} error={errors.subject} />
                <FormField as="textarea" rows={10} label="HTML content" className="font-mono text-sm" hint="The Quiz Master layout is added around this." value={form.html} onChange={set("html")} error={errors.html} />
                <FormField as="textarea" rows={6} label="Plain text" value={form.text} onChange={set("text")} error={errors.text} />
                {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
                <div className="flex flex-wrap gap-qm-2">
                  <Button onClick={save} loading={busy} disabled={!dirty}>Save template</Button>
                  <Button variant="secondary" onClick={() => apply(tpl)} disabled={!dirty}>Discard changes</Button>
                  <Button variant="danger" onClick={() => setConfirmReset(true)} disabled={!tpl.customised}>Reset to built-in</Button>
                </div>
                <h3 className="mb-qm-2 mt-qm-6 font-bold">Placeholders</h3>
                <p className="mb-qm-2 text-sm text-qm-muted-text">Write a placeholder in double braces, for example {"{{name}}"}. Only these can be used.</p>
                <ul className="space-y-1 text-sm" aria-label="Placeholders">
                  {(tpl.placeholders || []).map((p) => (
                    <li key={p.name}><code className="rounded bg-slate-100 px-1">{`{{${p.name}}}`}</code> {p.description}{p.sample ? <span className="text-qm-muted-text"> (example: {p.sample})</span> : null}</li>
                  ))}
                </ul>
              </Card>
              <Card>
                <h2 className="mb-qm-3 text-lg font-bold">Preview</h2>
                <p className="mb-qm-2 text-sm text-qm-muted-text">Shown with sample data. It updates as you type.</p>
                {previewError && <p role="alert" className="mb-qm-2 font-semibold text-qm-danger">{previewError}</p>}
                {preview && (
                  <>
                    <p className="mb-qm-2 text-sm"><span className="font-semibold">Subject:</span> {preview.subject}</p>
                    <iframe title="Email preview" sandbox="" srcDoc={preview.html} className="h-96 w-full rounded-qm border border-qm-border bg-white" />
                    {preview.text && <pre aria-label="Plain text preview" className="mt-qm-3 max-h-48 overflow-auto whitespace-pre-wrap rounded-qm bg-slate-50 p-qm-3 text-sm">{preview.text}</pre>}
                  </>
                )}
              </Card>
            </div>
            <h2 className="mb-qm-3 mt-qm-6 text-lg font-bold">History</h2>
            <CollectionView
              storageKey="admin-email-template-history"
              caption="Template history"
              columns={columns}
              items={history.items}
              getKey={(h) => h.id}
              loading={history.loading}
              error={history.error}
              hasMore={history.hasMore}
              onLoadMore={history.loadMore}
              emptyTitle="No changes yet"
              emptyText="Saved versions appear here."
            />
          </>
        )}
      </LoadingBlock>
      <ConfirmModal
        open={confirmReset}
        title="Reset to the built-in text?"
        message="Your customised subject and text will be replaced by the built-in text. The customised version stays in the history."
        confirmLabel="Reset"
        danger
        loading={busy}
        onConfirm={reset}
        onCancel={() => setConfirmReset(false)}
      />
      {!tpl && !state.loading && !state.error && <Link to="/admin/email-templates">Back to templates</Link>}
    </div>
  );
};
export default AdminEmailTemplateEditorPage;
