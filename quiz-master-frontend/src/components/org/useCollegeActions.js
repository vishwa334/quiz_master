import React, { useState } from "react";
import { toast } from "react-toastify";
import ConfirmModal from "../ui/ConfirmModal";
import ReasonModal from "../ui/ReasonModal";
import adminServices from "../../services/adminServices";
import { ACTION_LABELS, collegeActions } from "../../lib/stateMachines";

const NEEDS_REASON = { reject: true, suspend: true };

/**
 * Approve / Reject / Suspend / Reactivate for a college, only the moves the state machine allows.
 * Returns { actionsFor(college), modals }. `onUpdated(updatedCollege)` is called after a successful move.
 */
export default function useCollegeActions(onUpdated) {
  const [pending, setPending] = useState(null); // { college, action }
  const [busy, setBusy] = useState(false);

  const run = async (reason) => {
    const { college, action } = pending;
    setBusy(true);
    try {
      let updated;
      if (action === "approve") updated = await adminServices.approveCollege(college.id);
      else if (action === "reject") updated = await adminServices.rejectCollege(college.id, reason);
      else if (action === "suspend") updated = await adminServices.suspendCollege(college.id, reason);
      else updated = await adminServices.reactivateCollege(college.id);
      toast.success(`${college.name}: ${ACTION_LABELS[action].toLowerCase()} done`, { position: "top-center" });
      setPending(null);
      onUpdated(updated);
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
      setPending(null);
    } finally {
      setBusy(false);
    }
  };

  const actionsFor = (college) =>
    collegeActions(college.status).map((action) => ({
      key: action,
      label: ACTION_LABELS[action],
      danger: action === "reject" || action === "suspend",
      ariaLabel: `${ACTION_LABELS[action]} ${college.name}`,
      onClick: () => setPending({ college, action }),
    }));

  const action = pending && pending.action;
  const name = pending && pending.college.name;
  const modals = (
    <>
      <ReasonModal
        open={!!pending && !!NEEDS_REASON[action]}
        title={action === "reject" ? `Reject ${name}?` : `Suspend ${name}?`}
        message={action === "reject" ? "The application is closed. The applicant will not get access." : "Everyone in this college loses access until you reactivate it."}
        confirmLabel={action === "reject" ? "Reject application" : "Suspend college"}
        loading={busy}
        onConfirm={run}
        onCancel={() => setPending(null)}
      />
      <ConfirmModal
        open={!!pending && !NEEDS_REASON[action]}
        title={action === "approve" ? `Approve ${name}?` : `Reactivate ${name}?`}
        message={action === "approve" ? "The college becomes active and its first admin can sign in." : "The college and its members get access again."}
        confirmLabel={action === "approve" ? "Approve" : "Reactivate"}
        loading={busy}
        onConfirm={() => run()}
        onCancel={() => setPending(null)}
      />
    </>
  );
  return { actionsFor, modals };
}
