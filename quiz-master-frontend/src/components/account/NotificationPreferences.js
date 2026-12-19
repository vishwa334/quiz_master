import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import Card from "../ui/Card";
import Button from "../ui/Button";
import LoadingBlock from "../ui/LoadingBlock";
import recoveryServices from "../../services/recoveryServices";

/**
 * "Notification settings" on the profile: one switch per optional email. Emails that are always sent
 * (password reset, verification, results, certificates, security) show as on and locked, with the reason.
 */
const NotificationPreferences = () => {
  const [rows, setRows] = useState([]);
  const [state, setState] = useState({ loading: true, error: null });
  const [saved, setSaved] = useState([]);
  const [busy, setBusy] = useState(false);

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      const list = await recoveryServices.getPreferences();
      setRows(list || []);
      setSaved(list || []);
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: (e.api && e.api.message) || "Could not load your notification settings." });
    }
  }, []);
  useEffect(() => {
    load();
  }, [load]);

  const toggle = (category) => setRows((rs) => rs.map((r) => (r.category === category && !r.locked ? { ...r, enabled: !r.enabled } : r)));
  const dirty = rows.some((r, i) => saved[i] && r.enabled !== saved[i].enabled);

  const save = async () => {
    setBusy(true);
    try {
      const next = await recoveryServices.savePreferences(rows.filter((r) => !r.locked).map((r) => ({ category: r.category, enabled: r.enabled })));
      setRows(next || rows);
      setSaved(next || rows);
      toast.success("Notification settings saved", { position: "top-center" });
    } catch (e) {
      toast.error((e.api && e.api.message) || "Could not save your notification settings.", { position: "top-center" });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card className="mt-qm-6">
      <h2 className="text-lg font-bold">Notification settings</h2>
      <p className="mb-qm-4 text-qm-muted-text">Choose which optional emails you receive. Emails about your security, results and certificates are always sent.</p>
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        <ul className="divide-y divide-qm-border" aria-label="Email notifications">
          {rows.map((r) => {
            const id = `pref-${r.category}`;
            return (
              <li key={r.category} className="flex items-start gap-qm-3 py-qm-3">
                <input
                  id={id}
                  type="checkbox"
                  className="mt-1 h-5 w-5 shrink-0"
                  checked={r.enabled}
                  disabled={r.locked}
                  onChange={() => toggle(r.category)}
                  aria-describedby={`${id}-d`}
                />
                <div className="min-w-0">
                  <label htmlFor={id} className="font-semibold">{r.label}</label>
                  <p id={`${id}-d`} className="text-sm text-qm-muted-text">
                    {r.description}
                    {r.locked && <span className="font-semibold"> Always on{r.reason ? `: ${r.reason}` : ""}</span>}
                  </p>
                </div>
              </li>
            );
          })}
        </ul>
        {rows.length > 0 && <div className="mt-qm-4"><Button onClick={save} loading={busy} disabled={!dirty}>Save settings</Button></div>}
      </LoadingBlock>
    </Card>
  );
};
export default NotificationPreferences;
