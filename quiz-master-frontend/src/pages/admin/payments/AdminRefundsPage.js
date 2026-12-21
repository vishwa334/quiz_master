import React, { useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../../components/ui/PageHeader";
import CollectionView from "../../../components/ui/CollectionView";
import FormField from "../../../components/ui/FormField";
import FilterBar from "../../../components/ui/FilterBar";
import ActionMenu from "../../../components/ui/ActionMenu";
import ReasonModal from "../../../components/ui/ReasonModal";
import Badge from "../../../components/ui/Badge";
import { PayBadge, DemoBadge } from "../../../components/payments/PayBadge";
import RefundDecisionModal from "../../../components/payments/RefundDecisionModal";
import paymentServices from "../../../services/paymentServices";
import useCursorList from "../../../lib/useCursorList";
import usePageMeta from "../../../lib/usePageMeta";
import { paymentMessage, rupees } from "../../../lib/payments";
import { fmtDate } from "../../../lib/format";

const STATUSES = ["REQUESTED", "APPROVED", "PROCESSED", "FAILED", "REJECTED"];

/** Platform admin: the refund queue. Approve in full or part (with the "refund anyway" override after an attempt) or reject. */
const AdminRefundsPage = () => {
  usePageMeta("Refunds");
  const [status, setStatus] = useState("REQUESTED");
  const list = useCursorList(paymentServices.adminRefunds, { status });
  const [approving, setApproving] = useState(null);
  const [rejecting, setRejecting] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const run = async (call, done, close) => {
    setBusy(true);
    setError(null);
    try {
      await call();
      toast.success(done, { position: "top-center" });
      close(null);
      list.reload();
    } catch (e) {
      setError(paymentMessage(e.api, "That did not work. Please try again."));
    } finally {
      setBusy(false);
    }
  };

  const columns = [
    { key: "quiz", header: "Quiz", render: (r) => <span className="font-semibold">{r.quizTitle}</span> },
    { key: "buyer", header: "Buyer", render: (r) => r.buyerName },
    { key: "amount", header: "Refund", render: (r) => <span>{rupees(r.amountPaise)} of {rupees(r.paymentAmountPaise)} <DemoBadge gateway={r.gateway} /></span> },
    { key: "reason", header: "Reason", render: (r) => r.reason || "-" },
    { key: "attempt", header: "Attempt", render: (r) => (r.attemptSubmitted ? <Badge tone="warning">Attempt submitted</Badge> : "None") },
    { key: "status", header: "Status", render: (r) => <PayBadge status={r.status} /> },
    { key: "date", header: "Requested", render: (r) => fmtDate(r.requestedAt) },
    {
      key: "actions", header: "Actions",
      render: (r) => (
        <ActionMenu label={`Actions for the refund of ${r.quizTitle}`} actions={r.status === "REQUESTED" ? [
          { key: "approve", label: "Approve", ariaLabel: `Approve refund for ${r.quizTitle}`, onClick: () => { setError(null); setApproving(r); } },
          { key: "reject", label: "Reject", danger: true, ariaLabel: `Reject refund for ${r.quizTitle}`, onClick: () => { setError(null); setRejecting(r); } },
        ] : []} />
      ),
    },
  ];

  return (
    <div>
      <PageHeader title="Refunds" subtitle="Refund requests from buyers, and refunds you made directly." />
      <FilterBar label="Filter refunds">
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All</option>
          {STATUSES.map((s) => <option key={s} value={s}>{s === "REQUESTED" ? "Waiting for a decision" : s.charAt(0) + s.slice(1).toLowerCase()}</option>)}
        </FormField>
      </FilterBar>
      <CollectionView storageKey="admin-refunds" caption="Refunds" columns={columns} items={list.items} getKey={(r) => r.id} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No refunds here" emptyText="Refund requests from buyers appear here." />
      <RefundDecisionModal
        open={!!approving}
        title={approving ? `Approve refund for ${approving.quizTitle}` : ""}
        remainingPaise={approving ? approving.paymentAmountPaise - approving.paymentRefundedPaise : 0}
        attemptSubmitted={!!(approving && approving.attemptSubmitted)}
        loading={busy}
        error={error}
        onSubmit={(body) => run(() => paymentServices.approveRefund(approving.id, body), "Refund approved.", setApproving)}
        onCancel={() => setApproving(null)}
      />
      <ReasonModal
        open={!!rejecting}
        title="Reject this refund request?"
        message={rejecting ? `The buyer of ${rejecting.quizTitle} is told it was rejected, with your note.` : ""}
        confirmLabel="Reject"
        loading={busy}
        error={error}
        onConfirm={(note) => run(() => paymentServices.rejectRefund(rejecting.id, note), "Refund request rejected.", setRejecting)}
        onCancel={() => setRejecting(null)}
      />
    </div>
  );
};
export default AdminRefundsPage;
