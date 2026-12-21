import React, { useState } from "react";
import { toast } from "react-toastify";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import ConfirmModal from "../ui/ConfirmModal";
import ReasonModal from "../ui/ReasonModal";
import resultServices from "../../services/resultServices";
import { resultMessage, SKIP_REASONS } from "../../lib/resultRules";
import { plural } from "../../lib/plural";

/**
 * Staff certificate actions for one quiz: issue one (confirm), issue many (shows who was skipped and why), revoke (reason required).
 * State machine: none -> ISSUED -> REVOKED (a new certificate may be issued after a revoke). `onDone` reloads the list.
 * Returns {issueOne, issueMany, revoke, modals}; render `modals` once in the page.
 */
const useCertificateActions = ({ quizId, nameOf = (a) => `attempt ${a.id}`, onDone }) => {
  const [one, setOne] = useState(null);
  const [many, setMany] = useState(null);
  const [revoking, setRevoking] = useState(null);
  const [bulkResult, setBulkResult] = useState(null);
  const [busy, setBusy] = useState(false);
  const [reasonError, setReasonError] = useState(null);

  const doIssueOne = async () => {
    setBusy(true);
    try {
      await resultServices.issueCertificate(one.id);
      toast.success("Certificate issued. The student is emailed.", { position: "top-center" });
      setOne(null);
      if (onDone) onDone();
    } catch (e) {
      toast.error(resultMessage(e.api, "Could not issue the certificate."), { position: "top-center" });
      setOne(null);
      if (onDone) onDone();
    } finally {
      setBusy(false);
    }
  };

  const doIssueMany = async () => {
    setBusy(true);
    try {
      const res = await resultServices.issueCertificates(quizId, many.map((a) => a.id));
      setMany(null);
      setBulkResult({ ...res, names: Object.fromEntries(many.map((a) => [a.id, nameOf(a)])) });
      if (onDone) onDone();
    } catch (e) {
      toast.error(resultMessage(e.api, "Could not issue the certificates."), { position: "top-center" });
      setMany(null);
    } finally {
      setBusy(false);
    }
  };

  const doRevoke = async (reason) => {
    setBusy(true);
    setReasonError(null);
    try {
      await resultServices.revokeCertificate(revoking.certificateId, reason);
      toast.success("Certificate revoked", { position: "top-center" });
      setRevoking(null);
      if (onDone) onDone();
    } catch (e) {
      const api = e.api || {};
      if (api.fields && api.fields.reason) setReasonError(api.fields.reason);
      else {
        toast.error(resultMessage(api, "Could not revoke the certificate."), { position: "top-center" });
        setRevoking(null);
      }
    } finally {
      setBusy(false);
    }
  };

  const modals = (
    <>
      <ConfirmModal
        open={!!one}
        title="Issue certificate?"
        message={one ? `A certificate will be issued to ${nameOf(one)} and they are emailed.` : ""}
        confirmLabel="Issue certificate"
        loading={busy}
        onConfirm={doIssueOne}
        onCancel={() => setOne(null)}
      />
      <ConfirmModal
        open={!!many}
        title="Issue certificates?"
        message={many ? `${plural(many.length, "certificate")} will be issued to the selected students who passed, and each is emailed. Anyone who is not eligible is skipped.` : ""}
        confirmLabel="Issue certificates"
        loading={busy}
        onConfirm={doIssueMany}
        onCancel={() => setMany(null)}
      />
      <ReasonModal
        open={!!revoking}
        required
        error={reasonError}
        title="Revoke certificate?"
        message={revoking ? `The certificate of ${nameOf(revoking)} will show as revoked when anyone verifies it.` : ""}
        confirmLabel="Revoke certificate"
        loading={busy}
        onConfirm={doRevoke}
        onCancel={() => setRevoking(null)}
      />
      <Modal open={!!bulkResult} title="Certificates issued" onClose={() => setBulkResult(null)} labelledBy="qm-bulk-cert-title" footer={<Button onClick={() => setBulkResult(null)}>Close</Button>}>
        {bulkResult && (
          <div>
            <p role="status" className="font-semibold">{plural(bulkResult.issued, "certificate")} issued, {bulkResult.skippedCount} skipped.</p>
            {bulkResult.skipped && bulkResult.skipped.length > 0 && (
              <ul className="mt-qm-3 list-disc pl-qm-5 text-sm" aria-label="Skipped attempts">
                {bulkResult.skipped.map((s) => <li key={s.attemptId}>{bulkResult.names[s.attemptId] || `Attempt ${s.attemptId}`}: {SKIP_REASONS[s.reason] || s.reason}</li>)}
              </ul>
            )}
          </div>
        )}
      </Modal>
    </>
  );
  return { issueOne: setOne, issueMany: setMany, revoke: setRevoking, modals };
};
export default useCertificateActions;
