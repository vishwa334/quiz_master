import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import CollectionView from "../../components/ui/CollectionView";
import ActionMenu from "../../components/ui/ActionMenu";
import ReasonModal from "../../components/ui/ReasonModal";
import { PayBadge, DemoBadge } from "../../components/payments/PayBadge";
import paymentServices from "../../services/paymentServices";
import useCursorList from "../../lib/useCursorList";
import usePageMeta from "../../lib/usePageMeta";
import { downloadWithToast } from "../../lib/resultRules";
import { paymentMessage, rupees } from "../../lib/payments";
import { fmtDate } from "../../lib/format";

const latestRefund = (p) => (p.refunds && p.refunds.length ? p.refunds[0] : null);

/** My purchases (/my-purchases): every payment of the signed-in person, receipts and refund requests. Cursor list, Grid | Table. */
const MyPurchasesPage = () => {
  usePageMeta("My purchases");
  const navigate = useNavigate();
  const list = useCursorList(paymentServices.mine, {}, { limit: 20 });
  const [target, setTarget] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const submit = async (reason) => {
    setBusy(true);
    setError(null);
    try {
      await paymentServices.requestRefund(target.ref, reason);
      toast.success("Refund request sent. You will be emailed the decision.", { position: "top-center" });
      setTarget(null);
      list.reload();
    } catch (e) {
      setError(paymentMessage(e.api, "Could not send the refund request."));
    } finally {
      setBusy(false);
    }
  };

  const columns = [
    { key: "quiz", header: "Quiz", render: (p) => <span className="font-semibold">{p.quizTitle}</span> },
    { key: "amount", header: "Amount", render: (p) => <span>{rupees(p.amountPaise, p.currency)} <DemoBadge gateway={p.gateway} /></span> },
    { key: "status", header: "Status", render: (p) => <PayBadge status={p.status} /> },
    { key: "refund", header: "Refund", render: (p) => {
      const r = latestRefund(p);
      if (!r) return p.refundedPaise > 0 ? rupees(p.refundedPaise, p.currency) : "-";
      return <span className="inline-flex flex-wrap items-center gap-1"><PayBadge status={r.status} />{r.status === "PROCESSED" ? rupees(r.amountPaise, p.currency) : ""}</span>;
    } },
    { key: "date", header: "Date", render: (p) => fmtDate(p.paidAt || p.createdAt) },
    {
      key: "actions", header: "Actions",
      render: (p) => (
        <ActionMenu
          label={`Actions for the purchase of ${p.quizTitle}`}
          actions={[
            { key: "open", label: "Open quiz", onClick: () => navigate(`/quiz/${encodeURIComponent(p.quizSlug)}`) },
            ...(p.receiptAvailable ? [{ key: "receipt", label: "Download receipt", ariaLabel: `Download receipt for ${p.quizTitle}`, onClick: () => downloadWithToast(() => paymentServices.receipt(p.ref), `receipt-${p.ref}.pdf`, "Could not download the receipt.") }] : []),
            ...(p.canRequestRefund ? [{ key: "refund", label: "Request refund", ariaLabel: `Request refund for ${p.quizTitle}`, onClick: () => { setError(null); setTarget(p); } }] : []),
          ]}
        />
      ),
    },
  ];
  return (
    <div>
      <PageHeader title="My purchases" subtitle="Quizzes you bought, with receipts and refund status." actions={<Button to="/explore" variant="secondary">Explore quizzes</Button>} />
      <CollectionView
        storageKey="my-purchases"
        defaultView="grid"
        caption="My purchases"
        columns={columns}
        items={list.items}
        getKey={(p) => p.ref}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No purchases yet"
        emptyText="Paid quizzes you buy appear here."
        emptyAction={<Button to="/explore">Explore quizzes</Button>}
      />
      <ReasonModal
        open={!!target}
        title="Request a refund"
        message={target ? `Tell us why you want a refund for ${target.quizTitle}. An admin reviews every request.` : ""}
        confirmLabel="Send request"
        required
        loading={busy}
        error={error}
        onConfirm={submit}
        onCancel={() => setTarget(null)}
      />
    </div>
  );
};
export default MyPurchasesPage;
