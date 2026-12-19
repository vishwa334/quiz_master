import React, { useEffect, useRef, useState } from "react";
import { useNavigate } from "react-router-dom";
import Button from "../ui/Button";
import ConfirmModal from "../ui/ConfirmModal";
import { DemoBadge } from "./PayBadge";
import paymentServices from "../../services/paymentServices";
import { goTo, paymentMessage, rupees, safeRedirect } from "../../lib/payments";

/** Which gateway is active (DEMO shows a badge and "Purchase (demo)"). Failure to load just means "not DEMO". */
export const useGatewayConfig = (enabled = true) => {
  const [config, setConfig] = useState(null);
  useEffect(() => {
    if (!enabled) return undefined;
    let alive = true;
    paymentServices.config().then((c) => alive && setConfig(c)).catch(() => {});
    return () => { alive = false; };
  }, [enabled]);
  return config;
};

/**
 * Buy button for one paid quiz. STRIPE: the server returns a hosted page address and the buyer is sent there.
 * DEMO: the buyer confirms in a dialog, then the demo payment is completed. Both end on /payments/:ref/return.
 * Props: quizId, pricePaise (shown in the DEMO dialog), onNote(message) optional; other props go to the Button.
 */
const BuyButton = ({ quizId, pricePaise, currency = "INR", size = "lg", onError, ...rest }) => {
  const navigate = useNavigate();
  const config = useGatewayConfig(true);
  const demo = !!(config && config.demo);
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(null);
  const [demoCheckout, setDemoCheckout] = useState(null);
  const alive = useRef(true);
  useEffect(() => () => { alive.current = false; }, []);

  const fail = (e) => {
    const text = paymentMessage(e && e.api, "Could not start the purchase. Please try again.");
    setMessage(text);
    if (onError) onError(text, e && e.api);
  };

  const buy = async () => {
    setBusy(true);
    setMessage(null);
    try {
      const res = await paymentServices.checkout(quizId);
      if (!alive.current) return;
      if (res.checkoutUrl && safeRedirect(res.checkoutUrl)) {
        goTo(res.checkoutUrl);
        return;
      }
      if (res.completed) navigate(`/payments/${encodeURIComponent(res.paymentRef)}/return`);
      else if (res.gateway === "DEMO") setDemoCheckout(res);
      else fail({ api: { code: "PAYMENT_GATEWAY_ERROR" } });
    } catch (e) {
      if (alive.current) fail(e);
    } finally {
      if (alive.current) setBusy(false);
    }
  };

  const confirmDemo = async () => {
    setBusy(true);
    try {
      await paymentServices.demoComplete(demoCheckout.paymentRef);
      const ref = demoCheckout.paymentRef;
      setDemoCheckout(null);
      navigate(`/payments/${encodeURIComponent(ref)}/return`);
    } catch (e) {
      setDemoCheckout(null);
      fail(e);
    } finally {
      if (alive.current) setBusy(false);
    }
  };

  return (
    <span className="inline-flex flex-col items-start gap-1">
      <span className="inline-flex flex-wrap items-center gap-qm-2">
        <Button size={size} onClick={buy} loading={busy} {...rest}>{demo ? "Purchase (demo)" : "Buy now"}</Button>
        {demo && <DemoBadge gateway="DEMO" />}
      </span>
      {message && <span role="alert" className="text-sm font-semibold text-qm-danger">{message}</span>}
      <ConfirmModal
        open={!!demoCheckout}
        title="Confirm demo purchase"
        message={`This is a practice payment of ${rupees(demoCheckout ? demoCheckout.amountPaise : pricePaise, currency)}. No real money is charged.`}
        confirmLabel="Pay (demo)"
        loading={busy}
        onConfirm={confirmDemo}
        onCancel={() => setDemoCheckout(null)}
      />
    </span>
  );
};
export default BuyButton;
