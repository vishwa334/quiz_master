import React, { useState } from "react";
import { toast } from "react-toastify";
import PageHeader from "../../../components/ui/PageHeader";
import Button from "../../../components/ui/Button";
import Modal from "../../../components/ui/Modal";
import CollectionView from "../../../components/ui/CollectionView";
import FormField from "../../../components/ui/FormField";
import FilterBar from "../../../components/ui/FilterBar";
import ActionMenu from "../../../components/ui/ActionMenu";
import { PayBadge, DemoBadge } from "../../../components/payments/PayBadge";
import RefundDecisionModal from "../../../components/payments/RefundDecisionModal";
import paymentServices from "../../../services/paymentServices";
import useCursorList from "../../../lib/useCursorList";
import usePageMeta from "../../../lib/usePageMeta";
import { downloadWithToast } from "../../../lib/resultRules";
import { GATEWAYS, PAY_STATES, paymentMessage, rupees } from "../../../lib/payments";
import { fmtDate, fmtDateTime } from "../../../lib/format";

const STATUSES = ["CREATED", "PENDING", "PAID", "FAILED", "CANCELLED", "PARTIALLY_REFUNDED", "REFUNDED"];

const Row = ({ label, children }) => (<><dt className="text-qm-muted-text">{label}</dt><dd className="min-w-0 break-words">{children}</dd></>);

/** Platform admin: every payment, with filters, CSV export, detail and a direct refund. */
const AdminPaymentsPage = () => {
  usePageMeta("Payments");
  const [status, setStatus] = useState("");
  const [gateway, setGateway] = useState("");
  const [from, setFrom] = useState("");
  const [to, setTo] = useState("");
  const list = useCursorList(paymentServices.adminPayments, { status, gateway });
  const [detail, setDetail] = useState(null);
  const [refundOf, setRefundOf] = useState(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const open = async (ref) => {
    try { setDetail(await paymentServices.adminPayment(ref)); } catch (e) { toast.error(paymentMessage(e.api, "Could not load the payment."), { position: "top-center" }); }
  };
  const doRefund = async (body) => {
    setBusy(true);
    setError(null);
    try {
      await paymentServices.adminRefund(refundOf.ref, body);
      toast.success("Refund recorded.", { position: "top-center" });
      setRefundOf(null);
      list.reload();
    } catch (e) {
      setError(paymentMessage(e.api, "Could not refund this payment."));
    } finally {
      setBusy(false);
    }
  };
  const canRefund = (p) => p.status === "PAID" || p.status === "PARTIALLY_REFUNDED";

  const columns = [
    { key: "ref", header: "Reference", render: (p) => <span className="font-mono text-sm">{p.ref}</span> },
    { key: "quiz", header: "Quiz", render: (p) => p.quizTitle },
    { key: "buyer", header: "Buyer", render: (p) => <span>{p.buyerName}<span className="block text-xs text-qm-muted-text">{p.buyerEmail}</span></span> },
    { key: "amount", header: "Amount", render: (p) => <span>{rupees(p.amountPaise, p.currency)} <DemoBadge gateway={p.gateway} /></span> },
    { key: "gateway", header: "Gateway", render: (p) => p.gateway },
    { key: "status", header: "Status", render: (p) => <PayBadge status={p.status} /> },
    { key: "date", header: "Date", render: (p) => fmtDate(p.paidAt || p.createdAt) },
    {
      key: "actions", header: "Actions",
      render: (p) => (
        <ActionMenu label={`Actions for payment ${p.ref}`} actions={[
          { key: "view", label: "View details", onClick: () => open(p.ref) },
          ...(canRefund(p) ? [{ key: "refund", label: "Refund", danger: true, onClick: () => { setError(null); setRefundOf(p); } }] : []),
        ]} />
      ),
    },
  ];

  return (
    <div>
      <PageHeader
        title="Payments"
        subtitle="Every purchase on the platform. DEMO payments are practice payments."
        actions={<Button variant="secondary" onClick={() => downloadWithToast(() => paymentServices.adminExport({ status, gateway, from, to }), "payments.csv", "Could not export the payments.")}>Export CSV</Button>}
      />
      <FilterBar label="Filter payments">
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          {STATUSES.map((s) => <option key={s} value={s}>{PAY_STATES[s][0]}</option>)}
        </FormField>
        <FormField as="select" className="!mb-0" label="Gateway" value={gateway} onChange={(e) => setGateway(e.target.value)}>
          <option value="">All gateways</option>
          {GATEWAYS.map((g) => <option key={g} value={g}>{g}</option>)}
        </FormField>
        <FormField className="!mb-0" label="Export from" type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
        <FormField className="!mb-0" label="Export to" type="date" value={to} onChange={(e) => setTo(e.target.value)} />
      </FilterBar>
      <CollectionView storageKey="admin-payments" caption="Payments" columns={columns} items={list.items} getKey={(p) => p.ref} loading={list.loading} error={list.error} hasMore={list.hasMore} onLoadMore={list.loadMore} emptyTitle="No payments found" emptyText="Payments appear here when someone buys a paid quiz." />

      <Modal open={!!detail} title={detail ? `Payment ${detail.ref}` : ""} onClose={() => setDetail(null)} labelledBy="qm-payment-detail" footer={<Button variant="ghost" onClick={() => setDetail(null)}>Close</Button>}>
        {detail && (
          <dl className="grid grid-cols-[auto_1fr] gap-x-qm-4 gap-y-1 text-sm">
            <Row label="Quiz">{detail.quizTitle}</Row>
            <Row label="Buyer">{detail.buyerName} ({detail.buyerEmail})</Row>
            <Row label="Seller">{detail.sellerName || "Platform"}</Row>
            <Row label="Amount">{rupees(detail.amountPaise, detail.currency)} <DemoBadge gateway={detail.gateway} /></Row>
            <Row label="Status"><PayBadge status={detail.status} /></Row>
            <Row label="Commission">{detail.commissionRate != null ? `${detail.commissionRate}% = ${rupees(detail.commissionPaise)}` : "-"}</Row>
            <Row label="Seller share">{rupees(detail.sellerAmountPaise)}</Row>
            <Row label="Refunded">{rupees(detail.refundedPaise)}</Row>
            <Row label="Created">{fmtDateTime(detail.createdAt)}</Row>
            <Row label="Paid">{fmtDateTime(detail.paidAt)}</Row>
            {detail.failureReason && <Row label="Failure">{detail.failureReason}</Row>}
            {(detail.refunds || []).map((r) => <Row key={r.id} label={`Refund #${r.id}`}><PayBadge status={r.status} /> {rupees(r.amountPaise)}{r.reason ? ` - ${r.reason}` : ""}</Row>)}
          </dl>
        )}
      </Modal>
      <RefundDecisionModal
        open={!!refundOf}
        title={refundOf ? `Refund payment ${refundOf.ref}` : ""}
        remainingPaise={refundOf ? refundOf.amountPaise - refundOf.refundedPaise : 0}
        currency={refundOf ? refundOf.currency : "INR"}
        showOverride
        loading={busy}
        error={error}
        onSubmit={doRefund}
        onCancel={() => setRefundOf(null)}
      />
    </div>
  );
};
export default AdminPaymentsPage;
