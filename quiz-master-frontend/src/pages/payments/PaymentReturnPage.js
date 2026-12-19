import React, { useEffect, useRef, useState } from "react";
import { useParams } from "react-router-dom";
import Card from "../../components/ui/Card";
import Button from "../../components/ui/Button";
import { DemoBadge } from "../../components/payments/PayBadge";
import paymentServices from "../../services/paymentServices";
import usePageMeta from "../../lib/usePageMeta";
import { paymentMessage, rupees } from "../../lib/payments";
import { startLink } from "../../lib/publicQuiz";

export const POLL_MS = 2000;
export const MAX_POLLS = 15;
const OPEN = ["CREATED", "PENDING"];
const OK = ["PAID", "PARTIALLY_REFUNDED"];

/** /payments/:ref/return: waits for the payment to settle (the gateway confirms by webhook), then shows success or failure. */
const PaymentReturnPage = () => {
  usePageMeta("Payment");
  const { ref } = useParams();
  const [payment, setPayment] = useState(null);
  const [error, setError] = useState(null);
  const [timedOut, setTimedOut] = useState(false);
  const [round, setRound] = useState(0);
  const polls = useRef(0);

  useEffect(() => {
    let alive = true;
    let timer = null;
    polls.current = 0;
    setTimedOut(false);
    const tick = async () => {
      try {
        const p = await paymentServices.get(ref);
        if (!alive) return;
        setPayment(p);
        setError(null);
        if (OPEN.includes(p.status)) {
          polls.current += 1;
          if (polls.current >= MAX_POLLS) setTimedOut(true);
          else timer = setTimeout(tick, POLL_MS);
        }
      } catch (e) {
        if (alive) setError(paymentMessage(e.api, "Could not check your payment."));
      }
    };
    tick();
    return () => { alive = false; clearTimeout(timer); };
  }, [ref, round]);

  const status = payment && payment.status;
  const quizPath = payment ? `/quiz/${payment.quizSlug}` : "/explore";
  return (
    <div className="mx-auto max-w-xl p-qm-4 sm:p-qm-6">
      <Card as="section" aria-live="polite" className="text-center">
        {error && !payment && (
          <>
            <h1 className="text-2xl font-bold">We could not check your payment</h1>
            <p role="alert" className="mt-2 font-semibold text-qm-danger">{error}</p>
            <div className="mt-qm-4 flex justify-center gap-qm-2"><Button onClick={() => setRound((r) => r + 1)}>Try again</Button><Button to="/my-purchases" variant="secondary">My purchases</Button></div>
          </>
        )}
        {!error && !payment && <p role="status" className="py-qm-6 text-qm-muted-text">Checking your payment...</p>}
        {payment && OPEN.includes(status) && !timedOut && (
          <div role="status">
            <h1 className="text-2xl font-bold">Confirming your payment</h1>
            <p className="mt-2 text-qm-muted-text">Please wait while we confirm {rupees(payment.amountPaise, payment.currency)} for {payment.quizTitle}. Do not close this page.</p>
          </div>
        )}
        {payment && OPEN.includes(status) && timedOut && (
          <>
            <h1 className="text-2xl font-bold">Still confirming</h1>
            <p className="mt-2 text-qm-muted-text">The payment provider has not confirmed yet. If you were charged, access appears in My purchases within a few minutes.</p>
            <div className="mt-qm-4 flex justify-center gap-qm-2"><Button onClick={() => setRound((r) => r + 1)}>Check again</Button><Button to="/my-purchases" variant="secondary">My purchases</Button></div>
          </>
        )}
        {payment && OK.includes(status) && (
          <>
            <h1 className="text-2xl font-bold text-green-800">Payment successful</h1>
            <p className="mt-2 text-qm-muted-text">You paid {rupees(payment.amountPaise, payment.currency)} for <strong>{payment.quizTitle}</strong>. <DemoBadge gateway={payment.gateway} /></p>
            <div className="mt-qm-4 flex flex-wrap justify-center gap-qm-2">
              <Button to={startLink({ id: payment.quizId, durationMinutes: 0 })}>Start quiz</Button>
              <Button to="/my-purchases" variant="secondary">My purchases</Button>
            </div>
          </>
        )}
        {payment && ["FAILED", "CANCELLED"].includes(status) && (
          <>
            <h1 className="text-2xl font-bold text-qm-danger">{status === "CANCELLED" ? "Payment cancelled" : "Payment failed"}</h1>
            <p className="mt-2 text-qm-muted-text">{payment.failureReason || "You were not charged."} You can try again.</p>
            <div className="mt-qm-4 flex flex-wrap justify-center gap-qm-2"><Button to={quizPath}>Try again</Button><Button to="/my-purchases" variant="secondary">My purchases</Button></div>
          </>
        )}
        {payment && status === "REFUNDED" && (
          <>
            <h1 className="text-2xl font-bold">This payment was refunded</h1>
            <div className="mt-qm-4 flex justify-center"><Button to={quizPath}>View quiz</Button></div>
          </>
        )}
      </Card>
    </div>
  );
};
export default PaymentReturnPage;
