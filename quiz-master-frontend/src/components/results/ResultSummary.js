import React, { useCallback, useEffect, useState } from "react";
import { toast } from "react-toastify";
import Button from "../ui/Button";
import resultServices from "../../services/resultServices";
import { downloadWithToast, marks, pct, resultMessage, timeTaken } from "../../lib/resultRules";

const Tile = ({ label, value, hint }) => (
  <div className="rounded-qm border border-qm-border bg-qm-surface p-qm-3">
    <dt className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">{label}</dt>
    <dd className="mt-1 font-heading text-lg font-bold tabular-nums text-qm-text">{value}</dd>
    {hint && <dd className="text-xs text-qm-muted-text">{hint}</dd>}
  </div>
);

/** Horizontal bar of how many students got each grade. */
export const GradeBar = ({ distribution }) => {
  const total = distribution.reduce((s, g) => s + g.count, 0);
  if (!total) return null;
  return (
    <div aria-label="Grade distribution" className="mt-qm-3">
      <div className="flex h-5 overflow-hidden rounded-qm border border-qm-border" role="img" aria-label={distribution.map((g) => `${g.grade}: ${g.count}`).join(", ")}>
        {distribution.filter((g) => g.count > 0).map((g, i) => (
          <div key={g.grade} style={{ width: `${(g.count / total) * 100}%` }} className={i % 2 ? "bg-indigo-300" : "bg-indigo-500"} title={`${g.grade}: ${g.count}`} />
        ))}
      </div>
      <ul className="mt-1 flex flex-wrap gap-x-qm-4 text-sm text-qm-muted-text">
        {distribution.map((g) => <li key={g.grade}><span className="font-semibold text-qm-text">{g.grade}</span> {g.count}</li>)}
      </ul>
    </div>
  );
};

/** Attempts-tab strip: count, average, highest, lowest, pass rate, grade bar, average time, and Export CSV (staff within scope). */
const ResultSummary = ({ quizId, refreshKey = 0 }) => {
  const [s, setS] = useState(null);
  const [error, setError] = useState(null);
  const load = useCallback(async () => {
    setError(null);
    try {
      setS(await resultServices.summary(quizId));
    } catch (e) {
      setError(resultMessage(e.api, "Could not load the results summary."));
    }
  }, [quizId]);
  useEffect(() => { load(); }, [load, refreshKey]);

  const exportCsv = async () => {
    const ok = await downloadWithToast(() => resultServices.resultsCsv(quizId), `quiz-${quizId}-results.csv`, "Could not export the results.");
    if (ok) toast.success("Results exported", { position: "top-center" });
  };

  return (
    <section aria-label="Results summary" className="mb-qm-4 rounded-qm border border-qm-border bg-qm-surface p-qm-4">
      <div className="mb-qm-3 flex flex-wrap items-center justify-between gap-qm-2">
        <h2 className="text-base font-bold">Results at a glance</h2>
        <Button size="sm" variant="secondary" onClick={exportCsv}>Export CSV</Button>
      </div>
      {error && <p role="alert" className="font-semibold text-qm-danger">{error}</p>}
      {s && (s.count === 0 ? (
        <p className="text-qm-muted-text">No evaluated results yet.{s.held > 0 ? ` ${s.held} held.` : ""}</p>
      ) : (
        <>
          <dl className="grid grid-cols-2 gap-qm-3 sm:grid-cols-3 lg:grid-cols-6">
            <Tile label="Results" value={s.count} hint={`${s.published} published${s.held ? `, ${s.held} held` : ""}`} />
            <Tile label="Average" value={`${marks(s.averageScore)} (${pct(s.averagePercentage)})`} />
            <Tile label="Highest" value={`${marks(s.highestScore)} (${pct(s.highestPercentage)})`} />
            <Tile label="Lowest" value={`${marks(s.lowestScore)} (${pct(s.lowestPercentage)})`} />
            <Tile label="Pass rate" value={s.passRate === null || s.passRate === undefined ? "-" : pct(s.passRate)} hint={`${s.passed} passed, ${s.failed} failed`} />
            <Tile label="Average time" value={timeTaken(s.averageTimeSeconds)} />
          </dl>
          {s.gradeDistribution && <GradeBar distribution={s.gradeDistribution} />}
        </>
      ))}
    </section>
  );
};
export default ResultSummary;
