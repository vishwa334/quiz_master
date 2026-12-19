import React, { useCallback, useEffect, useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import Badge from "../../components/ui/Badge";
import Button from "../../components/ui/Button";
import adminServices from "../../services/adminServices";
import usePageMeta from "../../lib/usePageMeta";
import { fmtDate } from "../../lib/format";

/** Platform admin: every email template, built-in or customised. Open one to edit it. */
const AdminEmailTemplatesPage = () => {
  usePageMeta("Email templates");
  const [items, setItems] = useState([]);
  const [state, setState] = useState({ loading: true, error: null });

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      setItems((await adminServices.listEmailTemplates()) || []);
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load the templates." });
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);

  const columns = [
    { key: "label", header: "Template", render: (t) => <span className="font-semibold">{t.label}</span> },
    { key: "description", header: "Used for", render: (t) => t.description },
    { key: "status", header: "Text", render: (t) => <Badge tone={t.customised ? "primary" : "neutral"}>{t.customised ? "Customised" : "Built-in"}</Badge> },
    { key: "critical", header: "Sending", render: (t) => (t.critical ? <Badge tone="warning">Always sent</Badge> : <Badge tone="success">Can be switched off</Badge>) },
    { key: "updated", header: "Last changed", render: (t) => (t.updatedAt ? `${fmtDate(t.updatedAt)} (v${t.version})` : "-") },
    { key: "actions", header: "Edit", render: (t) => <Button size="sm" variant="secondary" to={`/admin/email-templates/${encodeURIComponent(t.key)}`} aria-label={`Edit template ${t.label}`}>Edit</Button> },
  ];

  return (
    <div>
      <PageHeader title="Email templates" subtitle="Change the subject and text of the emails the platform sends. Templates you have not changed use the built-in text." />
      <CollectionView
        storageKey="admin-email-templates"
        caption="Email templates"
        columns={columns}
        items={items}
        getKey={(t) => t.key}
        loading={state.loading}
        error={state.error}
        emptyTitle="No templates"
      />
    </div>
  );
};
export default AdminEmailTemplatesPage;
