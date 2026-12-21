import React, { useCallback, useEffect, useState } from "react";
import Card from "../ui/Card";
import Button from "../ui/Button";
import Badge from "../ui/Badge";
import LoadingBlock from "../ui/LoadingBlock";
import paymentServices from "../../services/paymentServices";
import { goTo, paymentMessage, safeRedirect } from "../../lib/payments";

const STATUS = {
  NOT_STARTED: ["Not connected", "warning"],
  PENDING: ["Setup not finished", "warning"],
  READY: ["Ready for payouts", "success"],
};

/** Creator's payout account: status, and "Connect payouts with Stripe" (hosted onboarding; DEMO is ready at once). */
const PayoutAccountCard = () => {
  const [account, setAccount] = useState(null);
  const [error, setError] = useState(null);
  const [loading, setLoading] = useState(true);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(null);

  const load = useCallback(() => {
    setLoading(true);
    setError(null);
    paymentServices.payoutAccount()
      .then(setAccount)
      .catch((e) => setError(paymentMessage(e.api, "Could not load your payout account.")))
      .finally(() => setLoading(false));
  }, []);
  useEffect(load, [load]);

  const connect = async () => {
    setBusy(true);
    setMessage(null);
    try {
      const res = await paymentServices.startOnboarding();
      if (res.url && safeRedirect(res.url)) { goTo(res.url); return; }
      if (res.account) setAccount(res.account);
      else load();
      setMessage("Payouts are connected.");
    } catch (e) {
      setMessage(paymentMessage(e.api, "Could not start the payout setup."));
    } finally {
      setBusy(false);
    }
  };

  const [label, tone] = account ? STATUS[account.status] || [account.status, "neutral"] : ["", "neutral"];
  const demo = account && account.gateway === "DEMO";
  return (
    <Card as="section" aria-labelledby="qm-payout-title">
      <div className="flex flex-wrap items-center gap-qm-2">
        <h2 id="qm-payout-title" className="text-lg font-bold">Payout account</h2>
        {demo && <Badge tone="warning">DEMO</Badge>}
      </div>
      <LoadingBlock loading={loading} error={error} onRetry={load}>
        {account && (
          <div className="mt-qm-3">
            <p><Badge tone={tone}>{label}</Badge>{account.accountHint && <span className="ml-2 text-sm text-qm-muted-text">{account.accountHint}</span>}</p>
            {account.status !== "READY" && <p className="mt-2 text-sm text-qm-muted-text">You need a connected account to publish paid quizzes and to receive your share of each sale.</p>}
            {account.status === "READY" && <p className="mt-2 text-sm text-qm-muted-text">Your share of each sale is paid to your connected account.</p>}
            {account.status !== "READY" && (
              <Button className="mt-qm-3" onClick={connect} loading={busy}>
                {demo ? "Connect payouts (demo)" : account.status === "PENDING" ? "Continue payout setup with Stripe" : "Connect payouts with Stripe"}
              </Button>
            )}
            {message && <p role="status" className="mt-2 text-sm font-semibold">{message}</p>}
          </div>
        )}
      </LoadingBlock>
    </Card>
  );
};
export default PayoutAccountCard;
