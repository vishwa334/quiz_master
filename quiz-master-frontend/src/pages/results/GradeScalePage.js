import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import ConfirmModal from "../../components/ui/ConfirmModal";
import LoadingBlock from "../../components/ui/LoadingBlock";
import resultServices from "../../services/resultServices";
import { validateBands, resultMessage } from "../../lib/resultRules";
import { fmtDate } from "../../lib/format";
import useSession from "../../lib/useSession";
import usePageMeta from "../../lib/usePageMeta";

const cell = "w-full rounded-qm border bg-white px-2 py-1.5 text-sm";

/**
 * Grade scale editor (/settings/grade-scale). College admin and creator edit their organisation's scale (and can reset it to the
 * platform default); the platform admin edits the platform default. Bands run from the highest minimum down; the last must start at 0.
 */
const GradeScalePage = () => {
  usePageMeta("Grade scale");
  const { roleKey } = useSession();
  const platform = roleKey === "PLATFORM_ADMIN";
  const [scale, setScale] = useState(null);
  const [bands, setBands] = useState([]);
  const [errors, setErrors] = useState({});
  const [state, setState] = useState({ loading: true, error: null });
  const [busy, setBusy] = useState(false);
  const [confirmReset, setConfirmReset] = useState(false);

  const apply = useCallback((s) => {
    setScale(s);
    setBands((s.bands || []).map((b) => ({ grade: b.grade, minPercent: String(b.minPercent) })));
    setErrors({});
  }, []);

  const load = useCallback(async () => {
    setState({ loading: true, error: null });
    try {
      apply(await (platform ? resultServices.getDefaultGradeScale() : resultServices.getGradeScale()));
      setState({ loading: false, error: null });
    } catch (e) {
      setState({ loading: false, error: resultMessage(e.api, "Could not load the grade scale.") });
    }
  }, [apply, platform]);
  useEffect(() => { load(); }, [load]);

  const setBand = (i, patch) => setBands((old) => old.map((b, j) => (j === i ? { ...b, ...patch } : b)));
  const addBand = () => setBands((old) => {
    if (old.length >= 12) return old;
    const next = [...old];
    const last = next[next.length - 1];
    // a new lowest grade goes under the current last one (which must then start above 0)
    next.push({ grade: "", minPercent: "0" });
    if (last && Number(last.minPercent) === 0) next[next.length - 2] = { ...last, minPercent: "" };
    return next;
  });
  const removeBand = (i) => setBands((old) => old.filter((_, j) => j !== i));

  const save = async (e) => {
    e.preventDefault();
    const found = validateBands(bands);
    setErrors(found);
    if (Object.keys(found).length) return;
    setBusy(true);
    const payload = bands.map((b) => ({ grade: b.grade.trim(), minPercent: Number(b.minPercent) }));
    try {
      apply(await (platform ? resultServices.saveDefaultGradeScale(payload) : resultServices.saveGradeScale(payload)));
      toast.success("Grade scale saved. It applies to results published from now on.", { position: "top-center" });
    } catch (err) {
      const api = err.api || {};
      const fields = api.fields || {};
      setErrors({ ...fields, form: Object.keys(fields).length ? null : resultMessage(api, "Could not save the grade scale.") });
    } finally {
      setBusy(false);
    }
  };

  const reset = async () => {
    setBusy(true);
    try {
      apply(await resultServices.resetGradeScale());
      toast.success("Back to the platform default", { position: "top-center" });
    } catch (err) {
      toast.error(resultMessage(err.api, "Could not reset the grade scale."), { position: "top-center" });
    } finally {
      setBusy(false);
      setConfirmReset(false);
    }
  };

  return (
    <div className="max-w-3xl">
      <PageHeader title="Grade scale" subtitle={platform ? "The platform default, used by every organisation that has not set its own." : "Which percentage earns which grade on your result cards."} />
      <LoadingBlock loading={state.loading} error={state.error} onRetry={load}>
        {scale && (
          <Card>
            <p className="mb-qm-4 text-sm text-qm-muted-text">
              {platform ? "Changes apply to results published from now on." : scale.usingDefault ? <><Badge>Platform default</Badge> You are using the platform default scale. Edit it to set your own.</> : <><Badge tone="primary">Your own scale</Badge> Last changed {fmtDate(scale.updatedAt)}.</>}
              {" "}Results already published keep the grade they were given. A quiz can turn grades off in its settings.
            </p>
            <form onSubmit={save} noValidate aria-label="Grade scale">
              <table className="w-full">
                <caption className="sr-only">Grades from the highest percentage down</caption>
                <thead><tr className="text-left text-sm text-qm-muted-text"><th className="pb-1">Grade</th><th className="pb-1">From percentage</th><th className="pb-1"><span className="sr-only">Remove</span></th></tr></thead>
                <tbody>
                  {bands.map((b, i) => {
                    const gErr = errors[`bands[${i}].grade`];
                    const pErr = errors[`bands[${i}].minPercent`];
                    return (
                      <tr key={i} className="align-top">
                        <td className="pr-qm-2 pb-qm-2">
                          <input aria-label={`Grade ${i + 1}`} aria-invalid={gErr ? "true" : undefined} maxLength={5} value={b.grade} onChange={(e) => setBand(i, { grade: e.target.value })} className={`${cell} ${gErr ? "border-qm-danger" : "border-slate-400"}`} />
                          {gErr && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{gErr}</p>}
                        </td>
                        <td className="pr-qm-2 pb-qm-2">
                          <input aria-label={`Minimum percentage for grade ${i + 1}`} aria-invalid={pErr ? "true" : undefined} inputMode="decimal" value={b.minPercent} onChange={(e) => setBand(i, { minPercent: e.target.value })} className={`${cell} ${pErr ? "border-qm-danger" : "border-slate-400"}`} />
                          {pErr && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{pErr}</p>}
                        </td>
                        <td className="pb-qm-2"><Button size="sm" variant="ghost" disabled={bands.length <= 1} aria-label={`Remove grade ${i + 1}`} onClick={() => removeBand(i)}>Remove</Button></td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
              {errors.form && <p role="alert" className="mb-qm-4 font-semibold text-qm-danger">{errors.form}</p>}
              <div className="mt-qm-2 flex flex-wrap gap-qm-2">
                <Button type="submit" loading={busy}>Save grade scale</Button>
                <Button variant="secondary" disabled={bands.length >= 12} onClick={addBand}>Add grade</Button>
                <Button variant="ghost" disabled={busy} onClick={() => apply(scale)}>Undo changes</Button>
                {!platform && !scale.usingDefault && <Button variant="ghost" disabled={busy} onClick={() => setConfirmReset(true)}>Reset to default</Button>}
              </div>
            </form>
          </Card>
        )}
      </LoadingBlock>
      <ConfirmModal open={confirmReset} title="Reset to the platform default?" message="Your own grade scale is deleted. Results already published keep their grades." confirmLabel="Reset" danger loading={busy} onConfirm={reset} onCancel={() => setConfirmReset(false)} />
    </div>
  );
};
export default GradeScalePage;
