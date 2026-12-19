import React, { useEffect, useState } from "react";
import PageHeader from "../../components/ui/PageHeader";
import LoadingBlock from "../../components/ui/LoadingBlock";
import CollectionView from "../../components/ui/CollectionView";
import EarningsSummaryCards from "../../components/payments/EarningsSummaryCards";
import PayoutAccountCard from "../../components/payments/PayoutAccountCard";
import { PayBadge, DemoBadge } from "../../components/payments/PayBadge";
import paymentServices from "../../services/paymentServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { paymentMessage, rupees } from "../../lib/payments";
import { fmtDate } from "../../lib/format";

/** Creator earnings (/creator/earnings): summary cards, payout account and every sale (cursor list, Grid | Table). */
const CreatorEarningsPage = () => {
  usePageMeta("Earnings");
  const [summary, setSummary] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);
  const list = useCursorList(paymentServices.creatorEarnings, {}, { limit: 20 });

  useEffect(() => {
    let alive = true;
    paymentServices.creatorSummary()
      .then((s) => alive && setSummary(s))
      .catch((e) => alive && setError(paymentMessage(e.api, "Could not load your earnings.")))
      .finally(() => alive && setLoading(false));
    return () => { alive = false; };
  }, []);

  const columns = [
    { key: "quiz", header: "Quiz", render: (e) => <span className="font-semibold">{e.quizTitle}</span> },
    { key: "buyer", header: "Buyer", render: (e) => e.buyerName || "-" },
    { key: "gross", header: "Sale", render: (e) => <span>{rupees(e.grossPaise)} <DemoBadge gateway={e.gateway} /></span> },
    { key: "fee", header: "Platform fee", render: (e) => rupees(e.commissionPaise) },
    { key: "net", header: "Your share", render: (e) => rupees(e.netPaise) },
    { key: "refunded", header: "Refunded", render: (e) => (e.refundedPaise ? rupees(e.refundedPaise) : "-") },
    { key: "status", header: "Status", render: (e) => <PayBadge status={e.status} /> },
    { key: "date", header: "Date", render: (e) => fmtDate(e.at) },
  ];

  return (
    <div>
      <PageHeader title="Earnings" subtitle="What your paid quizzes have earned, and how you get paid." />
      <div className="space-y-qm-6">
        <LoadingBlock loading={loading} error={error}>{summary && <EarningsSummaryCards summary={summary} />}</LoadingBlock>
        <PayoutAccountCard />
        <section aria-labelledby="qm-sales-title">
          <h2 id="qm-sales-title" className="mb-qm-3 text-lg font-bold">Sales</h2>
          <CollectionView
            storageKey="creator-earnings"
            defaultView="table"
            caption="Sales"
            columns={columns}
            items={list.items}
            getKey={(e) => e.id}
            loading={list.loading}
            error={list.error}
            hasMore={list.hasMore}
            onLoadMore={list.loadMore}
            emptyTitle="No sales yet"
            emptyText="When someone buys one of your paid quizzes, the sale appears here."
          />
        </section>
      </div>
    </div>
  );
};
export default CreatorEarningsPage;
