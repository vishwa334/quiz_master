import React from "react";
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import Card from "../ui/Card";
import StatCard from "../ui/StatCard";
import CollectionView from "../ui/CollectionView";
import { formatCell, formatMetric, rowsToItems } from "../../lib/reportRules";

// Colour-blind-safe set with enough contrast on white.
export const CHART_COLOURS = ["#4338ca", "#0f766e", "#b45309", "#be123c", "#475569"];

const summary = (s) => {
  const values = (s.points || []).map((p) => p.value);
  if (values.length === 0) return `${s.label}: no data for this period.`;
  const total = values.reduce((a, b) => a + b, 0);
  const peak = Math.max(...values);
  return `${s.label}: ${s.points.length} days, total ${formatMetric(total, s.unit)}, highest day ${formatMetric(peak, s.unit)}.`;
};

/** One day-by-day chart with a plain-text summary for screen readers. */
export const TrendChart = ({ series, colour }) => (
  <Card as="figure" className="m-0">
    <figcaption className="mb-qm-3 font-semibold text-qm-text">{series.label}</figcaption>
    <div role="img" aria-label={summary(series)} style={{ width: "100%", height: 220 }}>
      <ResponsiveContainer width="100%" height="100%">
        <LineChart data={series.points || []} margin={{ top: 4, right: 12, bottom: 0, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" stroke="#e2e8f0" />
          <XAxis dataKey="date" tick={{ fontSize: 12 }} minTickGap={32} />
          <YAxis tick={{ fontSize: 12 }} width={48} allowDecimals={series.unit !== "COUNT"} />
          <Tooltip formatter={(v) => formatMetric(v, series.unit)} />
          <Line type="monotone" dataKey="value" name={series.label} stroke={colour} strokeWidth={2} dot={false} />
        </LineChart>
      </ResponsiveContainer>
    </div>
    <p className="sr-only">{summary(series)}</p>
  </Card>
);

/** One small table of a dashboard (top quizzes, students at risk ...), with the Grid / Table toggle like every list. */
export const DashboardTable = ({ table }) => {
  const columns = (table.columns || []).map((c) => ({ key: c.key, header: c.label, render: (r) => formatCell(r[c.key], c.type) }));
  const items = React.useMemo(() => rowsToItems(table.columns || [], table.rows), [table]);
  return (
    <section aria-label={table.title} className="mb-qm-6">
      <h2 className="mb-qm-3 text-lg font-bold text-qm-text">{table.title}</h2>
      <CollectionView
        storageKey={`dash-${table.key}`}
        caption={table.title}
        columns={columns}
        items={items}
        getKey={(r) => r._row}
        emptyTitle="Nothing to show yet"
        emptyText="This fills in as people use the platform."
      />
    </section>
  );
};

/** Number cards, charts and tables of one dashboard response. */
const DashboardView = ({ dashboard }) => (
  <div>
    {(dashboard.metrics || []).length > 0 && (
      <ul aria-label="Key numbers" className="mb-qm-6 grid grid-cols-1 gap-qm-4 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4">
        {dashboard.metrics.map((m) => (
          <li key={m.key} title={m.hint || undefined}><StatCard label={m.label} value={formatMetric(m.value, m.unit)} hint={m.hint} /></li>
        ))}
      </ul>
    )}
    {(dashboard.series || []).length > 0 && (
      <div className="mb-qm-6 grid grid-cols-1 gap-qm-4 lg:grid-cols-2">
        {dashboard.series.map((s, i) => <TrendChart key={s.key} series={s} colour={CHART_COLOURS[i % CHART_COLOURS.length]} />)}
      </div>
    )}
    {(dashboard.tables || []).map((t) => <DashboardTable key={t.key} table={t} />)}
  </div>
);
export default DashboardView;
