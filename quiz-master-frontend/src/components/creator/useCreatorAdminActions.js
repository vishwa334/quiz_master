import React, { useState } from "react";
import { toast } from "react-toastify";
import ConfirmModal from "../ui/ConfirmModal";
import ReasonModal from "../ui/ReasonModal";
import creatorServices from "../../services/creatorServices";
import { creatorActions } from "../../lib/stateMachines";

/**
 * Suspend (with optional reason) / Reactivate for a creator, only the moves the state machine allows,
 * plus "Open public page". Returns { actionsFor(creator), modals }; `onUpdated(row)` runs after a successful move.
 */
export default function useCreatorAdminActions(onUpdated) {
  const [pending, setPending] = useState(null);
  const [busy, setBusy] = useState(false);

  const run = async (reason) => {
    const { creator, action } = pending;
    setBusy(true);
    try {
      const updated = action === "suspend" ? await creatorServices.adminSuspend(creator.id, reason) : await creatorServices.adminReactivate(creator.id);
      toast.success(`${creator.displayName}: ${action === "suspend" ? "suspended" : "reactivated"}`, { position: "top-center" });
      onUpdated(updated);
    } catch (e) {
      toast.error((e.api && e.api.message) || "That did not work.", { position: "top-center" });
    } finally {
      setBusy(false);
      setPending(null);
    }
  };

  const actionsFor = (creator) => [
    { key: "open", label: "Open public page", ariaLabel: `Open public page of ${creator.displayName}`, onClick: () => window.open(`/creator/${creator.slug}`, "_blank", "noopener,noreferrer") },
    ...creatorActions(creator.status).map((action) => ({
      key: action,
      label: action === "suspend" ? "Suspend" : "Reactivate",
      danger: action === "suspend",
      ariaLabel: `${action === "suspend" ? "Suspend" : "Reactivate"} ${creator.displayName}`,
      onClick: () => setPending({ creator, action }),
    })),
  ];

  const action = pending && pending.action;
  const name = pending && pending.creator.displayName;
  const modals = (
    <>
      <ReasonModal
        open={action === "suspend"}
        title={`Suspend ${name}?`}
        message="Their public page is hidden and they cannot use creator tools until you reactivate them."
        confirmLabel="Suspend creator"
        loading={busy}
        onConfirm={run}
        onCancel={() => setPending(null)}
      />
      <ConfirmModal
        open={action === "reactivate"}
        title={`Reactivate ${name}?`}
        message="Their public page and creator tools work again."
        confirmLabel="Reactivate"
        loading={busy}
        onConfirm={() => run()}
        onCancel={() => setPending(null)}
      />
    </>
  );
  return { actionsFor, modals };
}
