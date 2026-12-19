import React, { useEffect, useState } from "react";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import FormField from "../ui/FormField";
import { rupees, toPaise } from "../../lib/payments";

/**
 * Admin refund dialog (approve a request, or refund a payment directly). Full or partial amount, a note, and, when the buyer
 * already submitted an attempt (or `alwaysAskOverride`), the "Refund anyway" override.
 * onSubmit({amountPaise, note, overrideAfterAttempt}); a full refund sends what is left of the payment.
 */
const RefundDecisionModal = ({ open, title, remainingPaise, currency = "INR", attemptSubmitted = false, showOverride = false, loading, error, onSubmit, onCancel }) => {
  const [mode, setMode] = useState("full");
  const [amount, setAmount] = useState("");
  const [note, setNote] = useState("");
  const [override, setOverride] = useState(false);
  const [problem, setProblem] = useState(null);
  useEffect(() => {
    if (open) { setMode("full"); setAmount(""); setNote(""); setOverride(false); setProblem(null); }
  }, [open]);

  const submit = () => {
    const body = { note: note.trim() || undefined, overrideAfterAttempt: override, amountPaise: remainingPaise };
    if (mode === "partial") {
      const paise = toPaise(amount);
      if (!paise) return setProblem("Enter an amount in rupees, for example 250 or 250.50.");
      if (paise > remainingPaise) return setProblem(`The refund can be at most ${rupees(remainingPaise, currency)}.`);
      body.amountPaise = paise;
    }
    if (attemptSubmitted && !override) return setProblem("The buyer already submitted an attempt. Turn on \"Refund anyway\" to continue.");
    setProblem(null);
    return onSubmit(body);
  };

  return (
    <Modal
      open={open}
      title={title}
      onClose={onCancel}
      labelledBy="qm-refund-title"
      footer={<><Button variant="ghost" onClick={onCancel}>Cancel</Button><Button variant="danger" loading={loading} onClick={submit}>Refund</Button></>}
    >
      <fieldset className="mb-qm-4">
        <legend className="mb-1 text-sm font-semibold">Amount</legend>
        <label className="mr-qm-4 inline-flex items-center gap-2"><input type="radio" name="qm-refund-mode" checked={mode === "full"} onChange={() => setMode("full")} /> Full ({rupees(remainingPaise, currency)})</label>
        <label className="inline-flex items-center gap-2"><input type="radio" name="qm-refund-mode" checked={mode === "partial"} onChange={() => setMode("partial")} /> Partial</label>
      </fieldset>
      {mode === "partial" && <FormField label="Refund amount (INR)" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} hint={`At most ${rupees(remainingPaise, currency)}`} />}
      {(attemptSubmitted || showOverride) && (
        <div className={attemptSubmitted ? "mb-qm-4 rounded-qm border border-amber-200 bg-amber-50 p-qm-3 text-sm text-amber-900" : "mb-qm-4 text-sm"}>
          {attemptSubmitted && <p className="mb-2 font-semibold">The buyer has already submitted an attempt of this quiz.</p>}
          <label className="inline-flex items-center gap-2 font-semibold"><input type="checkbox" checked={override} onChange={(e) => setOverride(e.target.checked)} /> Refund anyway (after an attempt)</label>
        </div>
      )}
      <FormField label="Note (optional)" as="textarea" rows={3} maxLength={500} value={note} onChange={(e) => setNote(e.target.value)} hint="Shown to the buyer and recorded in the audit log." />
      {(problem || error) && <p role="alert" className="font-semibold text-qm-danger">{problem || error}</p>}
    </Modal>
  );
};
export default RefundDecisionModal;
