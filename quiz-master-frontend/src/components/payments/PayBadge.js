import React from "react";
import Badge from "../ui/Badge";
import { PAY_STATES } from "../../lib/payments";

/** Status badge for payments, refunds, earnings and settlements (own labels, so "Pending" never reads as an approval). */
export const PayBadge = ({ status }) => {
  const [label, tone] = PAY_STATES[status] || [status, "neutral"];
  return <Badge tone={tone}>{label}</Badge>;
};

/** Marks money that is not real. */
export const DemoBadge = ({ gateway }) => (gateway === "DEMO" ? <Badge tone="warning" title="Practice payment: no real money moved">DEMO</Badge> : null);
