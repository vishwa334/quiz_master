import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import StatCard from "../../components/ui/StatCard";
import FormField from "../../components/ui/FormField";
import LoadingBlock from "../../components/ui/LoadingBlock";
import adminServices from "../../services/adminServices";
import usePageMeta from "../../lib/usePageMeta";
import { providerLabel } from "../../lib/emailLabels";

const ROLE = { ACTIVE: "Active", PRIMARY: "Active", BACKUP: "Backup", AVAILABLE: "Available" };

/** Read-only email settings (they come from the server environment) plus a test email. */
const AdminEmailSettingsPage = () => {
  usePageMeta("Email settings");
  const [config, setConfig] = useState(null);
  const [error, setError] = useState(null);
  const [to, setTo] = useState("");
  const [toError, setToError] = useState(null);
  const [sending, setSending] = useState(false);

  const load = () => {
    setError(null);
    adminServices.getEmailConfig().then(setConfig).catch((e) => setError((e.api && e.api.message) || "Could not load the email settings."));
  };
  useEffect(load, []);

  const send = async (e) => {
    e.preventDefault();
    const address = to.trim();
    if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(address)) { setToError("Enter a valid email address."); return; }
    setToError(null);
    setSending(true);
    try {
      await adminServices.sendTestEmail(address);
      toast.success(`Test email queued for ${address}. Check the email log for its status.`, { position: "top-center" });
      setTo("");
    } catch (err) {
      const api = err.api || {};
      setToError((api.fields && api.fields.to) || api.message || "Could not queue the test email.");
    } finally {
      setSending(false);
    }
  };

  return (
    <div>
      <PageHeader title="Email settings" subtitle="Which service sends email. These values are set on the server and cannot be changed here." />
      <LoadingBlock loading={!config && !error} error={error} onRetry={load}>
        {config && (
          <>
            <div className="mb-qm-6 grid grid-cols-1 gap-qm-3 md:grid-cols-3">
              <StatCard label="Active provider" value={providerLabel(config.activeProvider)} />
              <StatCard label="Backup provider" value={config.backupProvider ? providerLabel(config.backupProvider) : "None"} hint="Used when the active one keeps failing" />
              <StatCard label="Sender" value={config.fromName || config.fromAddress} hint={config.fromAddress} />
            </div>
            <Card className="mb-qm-6">
              <h2 className="text-lg font-bold">Sent today</h2>
              <p className="text-sm text-qm-muted-text">Counted since 00:00 UTC. {config.schedulerEnabled ? `Queue is checked every ${config.pollInterval}.` : "The sending scheduler is switched off."}</p>
              <table className="mt-qm-3 min-w-full text-left text-sm">
                <caption className="sr-only">Emails sent today per provider</caption>
                <thead><tr><th scope="col" className="py-1 pr-4">Provider</th><th scope="col" className="py-1 pr-4">Role</th><th scope="col" className="py-1 pr-4">Sent today</th><th scope="col" className="py-1">Daily limit</th></tr></thead>
                <tbody>
                  {(config.providers || []).map((p) => (
                    <tr key={p.name} className="border-t border-qm-border">
                      <td className="py-1 pr-4 font-semibold">{providerLabel(p.name)}</td>
                      <td className="py-1 pr-4">{ROLE[p.role] || p.role}</td>
                      <td className="py-1 pr-4">{p.sentToday}</td>
                      <td className="py-1">{p.dailyLimit === 0 ? "Unlimited" : p.dailyLimit}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </Card>
          </>
        )}
      </LoadingBlock>
      <Card>
        <h2 className="text-lg font-bold">Send a test email</h2>
        <form onSubmit={send} noValidate className="mt-qm-3 max-w-md">
          <FormField label="Send to" type="email" value={to} onChange={(e) => setTo(e.target.value)} error={toError} hint="The test email is queued and sent like any other." />
          <Button type="submit" loading={sending}>Send test email</Button>
        </form>
      </Card>
    </div>
  );
};
export default AdminEmailSettingsPage;
