import React, { useState } from "react";
import { toast } from "react-toastify";
import Button from "../ui/Button";
import ConfirmModal from "../ui/ConfirmModal";
import attemptServices from "../../services/attemptServices";
import { publishSummary } from "../../lib/attemptRules";
import { plural } from "../../lib/plural";
import { apiMessage } from "../../lib/quizRules";

/**
 * "Publish results": every evaluated attempt (`attemptIds` empty) or the chosen ones. Confirms first, because students are
 * emailed and a published result is final. `onDone(response)` after the server answers.
 */
const PublishResultsButton = ({ quizId, attemptIds = [], label, variant = "primary", disabled = false, onDone, size }) => {
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const chosen = attemptIds.length > 0;

  const run = async () => {
    setBusy(true);
    try {
      const res = await attemptServices.publish(quizId, chosen ? attemptIds : undefined);
      toast.success(publishSummary(res), { position: "top-center" });
      setOpen(false);
      if (onDone) onDone(res);
    } catch (e) {
      toast.error(apiMessage(e.api, "Could not publish the results."), { position: "top-center" });
      setOpen(false);
    } finally {
      setBusy(false);
    }
  };

  return (
    <>
      <Button variant={variant} size={size} disabled={disabled} onClick={() => setOpen(true)}>{label || (chosen ? `Publish selected (${attemptIds.length})` : "Publish all evaluated")}</Button>
      <ConfirmModal
        open={open}
        title="Publish results?"
        message={chosen
          ? `${plural(attemptIds.length, "student")} will see their score and get an email. This cannot be undone.`
          : "Every evaluated result you can see will be shown to its student, who also gets an email. Attempts that still have answers to mark are skipped. This cannot be undone."}
        confirmLabel="Publish"
        loading={busy}
        onConfirm={run}
        onCancel={() => setOpen(false)}
      />
    </>
  );
};
export default PublishResultsButton;
