import React from "react";
import PageHeader from "../../../components/ui/PageHeader";
import CollectionView from "../../../components/ui/CollectionView";
import { PayBadge, DemoBadge } from "../../../components/payments/PayBadge";
import paymentServices from "../../../services/paymentServices";
import useCursorList from "../../../lib/useCursorList";
import usePageMeta from "../../../lib/usePageMeta";
import { rupees } from "../../../lib/payments";
import { fmtDate } from "../../../lib/format";

/** Platform admin: what was paid (or simulated, in DEMO) to creators. */
const AdminSettlementsPage = () => {
  usePageMeta("Settlements");
  const list = useCursorList(paymentServices.settlements, {});
  const columns = [
    { key: "creator", header: "Creator", render: (s) => <span className="font-semibold">{s.sellerName || `User ${s.sellerUserId}`}</span> },
    { key: "ref", header: "Payment", render: (s) => <span className="font-mono text-sm">{s.paymentRef}</span> },
    { key: "amount", header: "Amount", render: (s) => <span>{rupees(s.amountPaise)} <DemoBadge gateway={s.gateway} /></span> },
    { key: "gateway", header: "Gateway", render: (s) => s.gateway },
    { key: "reference", header: "Reference", render: (s) => s.reference || "-" },
    { key: "status", header: "Status", render: (s) => <PayBadge status={s.status} /> },
    { key: "date", header: "Date", render: (s) => fmtDate(s.createdAt) },
  ];
  return (
    <div>
      <PageHeader title="Settlements" subtitle="Creator payouts. DEMO settlements are simulated." />
      <CollectionView storageKey="admin-settlements" caption="Settlements" columns={columns} items={list.items} getKey={(s) => s.id} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No settlements yet" emptyText="Settlements appear when creators are paid." />
    </div>
  );
};
export default AdminSettlementsPage;
