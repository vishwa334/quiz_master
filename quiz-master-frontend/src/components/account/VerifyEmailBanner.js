import React, { useEffect, useState } from "react";
import Button from "../ui/Button";
import recoveryServices from "../../services/recoveryServices";
import { updateSession } from "../../lib/session";

export const RESEND_COOLDOWN_SECONDS = 60;

/** Soft email verification: a banner for signed-in people whose address is not confirmed yet, with Resend (cooldown). */
const VerifyEmailBanner = () => {
  const [busy, setBusy] = useState(false);
  const [wait, setWait] = useState(0);
  const [note, setNote] = useState({ tone: "", text: "" });

  useEffect(() => {
    if (wait <= 0) return undefined;
    const t = setTimeout(() => setWait((w) => w - 1), 1000);
    return () => clearTimeout(t);
  }, [wait]);

  const resend = async () => {
    setBusy(true);
    setNote({ tone: "", text: "" });
    try {
      await recoveryServices.requestVerification();
      setNote({ tone: "ok", text: "We sent a new link. Check your inbox (and spam folder)." });
      setWait(RESEND_COOLDOWN_SECONDS);
    } catch (e) {
      const api = e && e.api;
      if (api && api.code === "ALREADY_VERIFIED") {
        updateSession({ emailVerified: true });
        return;
      }
      if (api && api.status === 429) {
        setNote({ tone: "error", text: "Too many requests. Please wait a while before asking again." });
        setWait(RESEND_COOLDOWN_SECONDS);
      } else {
        setNote({ tone: "error", text: (api && api.message) || "Could not send the link. Please try again." });
      }
    } finally {
      setBusy(false);
    }
  };

  return (
    <div role="region" aria-label="Verify your email" className="flex flex-wrap items-center gap-x-qm-4 gap-y-qm-2 border-b border-amber-300 bg-amber-50 px-qm-4 py-qm-2 text-sm text-amber-900">
      <p className="min-w-0 flex-1 font-semibold">Please verify your email address. We sent you a link when you signed up.</p>
      {note.text && <p role={note.tone === "error" ? "alert" : "status"} className={note.tone === "error" ? "font-semibold text-qm-danger" : "font-semibold"}>{note.text}</p>}
      <Button size="sm" variant="secondary" loading={busy} disabled={wait > 0} onClick={resend}>
        {wait > 0 ? `Resend in ${wait}s` : "Resend link"}
      </Button>
    </div>
  );
};
export default VerifyEmailBanner;
