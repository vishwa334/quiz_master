import React from "react";
import StatCard from "../ui/StatCard";
import Badge from "../ui/Badge";
import { rupees } from "../../lib/payments";

const Cards = ({ totals, label }) => (
  <div>
    {label}
    <div className="grid grid-cols-1 gap-qm-3 sm:grid-cols-2 lg:grid-cols-4">
      <StatCard label="Sales" value={totals.sales} />
      <StatCard label="Your earnings (net)" value={rupees(totals.netPaise)} hint={`Gross ${rupees(totals.grossPaise)}, platform fee ${rupees(totals.commissionPaise)}`} />
      <StatCard label="Held / pending" value={rupees(totals.heldPaise + totals.pendingPaise)} hint={`Held ${rupees(totals.heldPaise)}, pending ${rupees(totals.pendingPaise)}`} />
      <StatCard label="Paid out" value={rupees(totals.paidOutPaise)} hint={`Refunded ${rupees(totals.refundedPaise)}`} />
    </div>
  </div>
);

/** Real earnings, and (only when there are any) DEMO earnings kept apart and marked. */
const EarningsSummaryCards = ({ summary }) => {
  const demo = summary.demo;
  const hasDemo = demo && (demo.sales > 0 || demo.grossPaise > 0);
  return (
    <div className="space-y-qm-4">
      <Cards totals={summary.real} label={<h2 className="mb-qm-2 text-lg font-bold">Earnings</h2>} />
      {hasDemo && <Cards totals={demo} label={<h2 className="mb-qm-2 flex items-center gap-qm-2 text-lg font-bold">Demo earnings <Badge tone="warning">DEMO</Badge><span className="text-sm font-normal text-qm-muted-text">practice sales, not real money</span></h2>} />}
    </div>
  );
};
export default EarningsSummaryCards;
