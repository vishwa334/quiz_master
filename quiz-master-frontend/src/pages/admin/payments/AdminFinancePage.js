import React, { useEffect, useState } from "react";
import PageHeader from "../../../components/ui/PageHeader";
import FormField from "../../../components/ui/FormField";
import FilterBar from "../../../components/ui/FilterBar";
import StatCard from "../../../components/ui/StatCard";
import Badge from "../../../components/ui/Badge";
import LoadingBlock from "../../../components/ui/LoadingBlock";
import paymentServices from "../../../services/paymentServices";
import usePageMeta from "../../../lib/usePageMeta";
import { paymentMessage, rupees } from "../../../lib/payments";

const ymd = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
const defaultRange = () => {
  const to = new Date();
  const from = new Date(to.getFullYear(), to.getMonth(), 1);
  return { from: ymd(from), to: ymd(to) };
};

const Totals = ({ t, title }) => (
  <section aria-label={title} className="mb-qm-6">
    {title}
    <div className="grid grid-cols-2 gap-qm-3 lg:grid-cols-5">
      <StatCard label="Payments" value={t.payments} />
      <StatCard label="Gross sales" value={rupees(t.grossPaise)} />
      <StatCard label="Refunded" value={rupees(t.refundedPaise)} />
      <StatCard label="Platform commission" value={rupees(t.commissionPaise)} />
      <StatCard label="Creators' net" value={rupees(t.creatorNetPaise)} />
    </div>
  </section>
);

/** Platform admin: totals for a date range. Real money and DEMO payments are never added together. */
const AdminFinancePage = () => {
  usePageMeta("Finance summary");
  const [range, setRange] = useState(defaultRange);
  const [data, setData] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);
  const invalid = !range.from || !range.to || range.from > range.to;

  useEffect(() => {
    if (invalid) return undefined;
    let alive = true;
    setLoading(true);
    setError(null);
    paymentServices.finance({ from: range.from, to: range.to })
      .then((d) => alive && setData(d))
      .catch((e) => alive && setError(paymentMessage(e.api, "Could not load the summary.")))
      .finally(() => alive && setLoading(false));
    return () => { alive = false; };
  }, [range, invalid]);

  const hasDemo = data && data.demo && data.demo.payments > 0;
  return (
    <div>
      <PageHeader title="Finance summary" subtitle="Real sales for the dates you choose (YYYY-MM-DD, India time)." />
      <FilterBar label="Date range">
        <FormField className="!mb-0" label="From" type="date" value={range.from} onChange={(e) => setRange({ ...range, from: e.target.value })} />
        <FormField className="!mb-0" label="To" type="date" value={range.to} onChange={(e) => setRange({ ...range, to: e.target.value })} error={invalid && range.from && range.to ? "The end date must not be before the start date." : undefined} />
      </FilterBar>
      <LoadingBlock loading={loading && !invalid} error={error}>
        {data && !invalid && (
          <>
            <Totals t={data.real} title={<h2 className="mb-qm-2 text-lg font-bold">Real payments ({data.from} to {data.to})</h2>} />
            {hasDemo && <Totals t={data.demo} title={<h2 className="mb-qm-2 flex items-center gap-qm-2 text-lg font-bold">Demo payments <Badge tone="warning">DEMO</Badge><span className="text-sm font-normal text-qm-muted-text">practice, not counted above</span></h2>} />}
          </>
        )}
      </LoadingBlock>
    </div>
  );
};
export default AdminFinancePage;
