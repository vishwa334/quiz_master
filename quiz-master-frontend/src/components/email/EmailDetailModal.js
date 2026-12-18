import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import Badge from "../ui/Badge";
import StatusBadge from "../ui/StatusBadge";
import ConfirmModal from "../ui/ConfirmModal";
import LoadingBlock from "../ui/LoadingBlock";
import adminServices from "../../services/adminServices";
import { ATTEMPT_LABELS, emailActions, providerLabel, templateLabel } from "../../lib/emailLabels";
import { fmtDateTime } from "../../lib/format";

const TONE = { SUCCESS: "success", RETRYABLE: "warning", PERMANENT: "danger" };
const CONFIRM = {
  retry: { title: "Retry this email?", message: "It goes back in the queue and is sent again, starting with a fresh set of attempts.", label: "Retry", danger: false },
  cancel: { title: "Cancel this email?", message: "It will not be sent. This cannot be undone.", label: "Cancel email", danger: true },
};

/** Email detail with the attempts timeline. Retry / Cancel only when the email's state allows them. */
const EmailDetailModal = ({ emailId, onClose, onChanged }) => {
  const [detail, setDetail] = useState(null);
  const [error, setError] = useState(null);
  const [pending, setPending] = useState(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!emailId) return undefined;
    let live = true;
    setDetail(null);
    setError(null);
    adminServices.getEmail(emailId).then((d) => live && setDetail(d)).catch((e) => live && setError((e.api && e.api.message) || "Could not load the email."));
    return () => { live = false; };
  }, [emailId]);

  const run = async () => {
    setBusy(true);
    try {
      const updated = pending === "retry" ? await adminServices.retryEmail(emailId) : await adminServices.cancelEmail(emailId);
      toast.success(pending === "retry" ? "Email queued again." : "Email cancelled.", { position: "top-center" });
      onChanged(updated);
      const fresh = await adminServices.getEmail(emailId);
      setDetail(fresh);
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setPending(null);
      setBusy(false);
    }
  };

  const email = detail && detail.email;
  const can = email ? emailActions(email.status) : { retry: false, cancel: false };
  return (
    <>
      <Modal
        open={!!emailId}
        title={email ? email.subject : "Email"}
        onClose={onClose}
        wide
        footer={
          <>
            {can.retry && <Button onClick={() => setPending("retry")}>Retry</Button>}
            {can.cancel && <Button variant="danger" onClick={() => setPending("cancel")}>Cancel email</Button>}
            <Button variant="ghost" onClick={onClose}>Close</Button>
          </>
        }
      >
        <LoadingBlock loading={!detail && !error} error={error}>
          {email && (
            <div>
              <dl className="grid grid-cols-1 gap-qm-2 sm:grid-cols-2">
                <div><dt className="text-sm font-semibold text-qm-muted-text">To</dt><dd>{email.toName ? `${email.toName} <${email.toAddress}>` : email.toAddress}</dd></div>
                <div><dt className="text-sm font-semibold text-qm-muted-text">Type</dt><dd>{templateLabel(email.template)}</dd></div>
                <div><dt className="text-sm font-semibold text-qm-muted-text">Status</dt><dd><StatusBadge status={email.status} /></dd></div>
                <div><dt className="text-sm font-semibold text-qm-muted-text">Provider</dt><dd>{providerLabel(email.providerUsed)}</dd></div>
                <div><dt className="text-sm font-semibold text-qm-muted-text">Created</dt><dd>{fmtDateTime(email.createdAt)}</dd></div>
                <div><dt className="text-sm font-semibold text-qm-muted-text">Sent</dt><dd>{fmtDateTime(email.sentAt)}</dd></div>
                {email.nextAttemptAt && ["QUEUED", "RETRYING"].includes(email.status) && (
                  <div><dt className="text-sm font-semibold text-qm-muted-text">Next attempt</dt><dd>{fmtDateTime(email.nextAttemptAt)}</dd></div>
                )}
              </dl>
              {email.lastError && <p className="mt-qm-3 rounded-qm bg-red-50 p-qm-3 text-red-900"><span className="font-semibold">Last error:</span> {email.lastError}</p>}
              <h3 className="mt-qm-6 text-base font-bold">Attempts</h3>
              {detail.attempts.length === 0 ? (
                <p className="text-qm-muted-text">No attempts yet.</p>
              ) : (
                <ol className="mt-qm-2 space-y-qm-2" aria-label="Attempts timeline">
                  {detail.attempts.map((a) => (
                    <li key={a.attemptNo} className="rounded-qm border border-qm-border p-qm-3">
                      <div className="flex flex-wrap items-center gap-qm-2">
                        <span className="font-semibold">Attempt {a.attemptNo}</span>
                        <Badge tone={TONE[a.outcome] || "neutral"}>{ATTEMPT_LABELS[a.outcome] || a.outcome}</Badge>
                        <span className="text-sm text-qm-muted-text">{providerLabel(a.provider)} - {fmtDateTime(a.startedAt)}</span>
                      </div>
                      {a.error && <p className="mt-1 text-sm text-red-900">{a.error}</p>}
                    </li>
                  ))}
                </ol>
              )}
            </div>
          )}
        </LoadingBlock>
      </Modal>
      <ConfirmModal
        open={!!pending}
        title={pending ? CONFIRM[pending].title : ""}
        message={pending ? CONFIRM[pending].message : ""}
        confirmLabel={pending ? CONFIRM[pending].label : "Confirm"}
        cancelLabel="Back"
        danger={pending ? CONFIRM[pending].danger : false}
        loading={busy}
        onConfirm={run}
        onCancel={() => setPending(null)}
      />
    </>
  );
};
export default EmailDetailModal;
