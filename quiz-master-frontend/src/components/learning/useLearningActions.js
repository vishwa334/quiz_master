import React, { useState } from "react";
import { toast } from "react-toastify";
import ConfirmModal from "../ui/ConfirmModal";
import ReasonModal from "../ui/ReasonModal";
import learningServices from "../../services/learningServices";
import { can, learningMessage } from "../../lib/learningRules";

const notify = (msg) => toast.success(msg, { position: "top-center" });

/**
 * Author-side status actions of an item (the server's allowedActions decide what is offered):
 * Submit for review / Publish, Unpublish, Move to draft, Archive, Restore, Discard pending changes, Delete draft.
 * `onChanged(updatedItem|null)` runs after each move (null after a delete); `onEdit(item)` opens the editor.
 */
export default function useLearningActions({ onChanged, onEdit, onError }) {
  const [confirm, setConfirm] = useState(null); // {item, kind}
  const [busy, setBusy] = useState(false);

  const run = async (call, done) => {
    try {
      const updated = await call();
      if (done) notify(done);
      onChanged && onChanged(updated);
      return true;
    } catch (e) {
      const msg = learningMessage(e);
      if (onError) onError(msg); else toast.error(msg, { position: "top-center" });
      return false;
    }
  };

  const itemsFor = (item) => {
    const a = [];
    if (onEdit && can(item, "EDIT")) a.push({ key: "edit", label: "Edit", onClick: () => onEdit(item) });
    if (can(item, "SUBMIT")) a.push({ key: "submit", label: "Submit for review", onClick: () => run(() => learningServices.submit(item.id), "Submitted for review.") });
    if (can(item, "PUBLISH")) a.push({ key: "publish", label: "Publish", onClick: () => run(() => learningServices.publish(item.id), "Published.") });
    if (can(item, "UNPUBLISH")) a.push({ key: "unpublish", label: "Unpublish", onClick: () => setConfirm({ item, kind: "unpublish" }) });
    if (can(item, "WITHDRAW")) a.push({ key: "withdraw", label: "Withdraw from review", onClick: () => run(() => learningServices.toDraft(item.id), "Moved back to draft.") });
    if (can(item, "MOVE_TO_DRAFT")) a.push({ key: "draft", label: "Move to draft", onClick: () => run(() => learningServices.toDraft(item.id), "Moved to draft.") });
    if (can(item, "DISCARD_REVISION")) a.push({ key: "discard", label: "Discard pending changes", onClick: () => setConfirm({ item, kind: "discard" }) });
    if (can(item, "UNARCHIVE")) a.push({ key: "unarchive", label: "Restore from archive", onClick: () => run(() => learningServices.unarchive(item.id), "Restored as a draft.") });
    if (can(item, "ARCHIVE")) a.push({ key: "archive", label: "Archive", onClick: () => setConfirm({ item, kind: "archive" }) });
    if (can(item, "DELETE")) a.push({ key: "delete", label: "Delete draft", danger: true, onClick: () => setConfirm({ item, kind: "delete" }) });
    return a;
  };

  const COPY = {
    unpublish: ["Unpublish this content?", "Readers will no longer see it. You can publish it again later.", "Unpublish", () => learningServices.unpublish(confirm.item.id), "Unpublished.", false],
    archive: ["Archive this content?", "It is hidden from readers. You can restore it as a draft.", "Archive", () => learningServices.archive(confirm.item.id), "Archived.", false],
    discard: ["Discard pending changes?", "The live version stays as it is; your waiting edit is removed.", "Discard changes", () => learningServices.discardRevision(confirm.item.id), "Pending changes discarded.", true],
    delete: ["Delete this draft?", "It has never been published, so it is removed for good.", "Delete", async () => { await learningServices.remove(confirm.item.id); return null; }, "Draft deleted.", true],
  };
  const c = confirm ? COPY[confirm.kind] : null;
  const dialogs = (
    <ConfirmModal
      open={!!confirm}
      title={c ? c[0] : ""}
      message={c ? c[1] : ""}
      confirmLabel={c ? c[2] : "Confirm"}
      danger={c ? c[5] : false}
      loading={busy}
      onConfirm={async () => {
        setBusy(true);
        await run(c[3], c[4]);
        setBusy(false);
        setConfirm(null);
      }}
      onCancel={() => setConfirm(null)}
    />
  );
  return { itemsFor, dialogs, run };
}

/** Platform-admin moves: approve, reject (reason), take down (reason), restore. */
export function useLearningAdminActions({ onChanged, onPreview }) {
  const [reason, setReason] = useState(null); // {item, kind: reject|takedown}
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);

  const run = async (call, done) => {
    try {
      const updated = await call();
      notify(done);
      onChanged && onChanged(updated);
      return true;
    } catch (e) {
      toast.error(learningMessage(e), { position: "top-center" });
      return false;
    }
  };
  const idOf = (row) => row.itemId || row.id;

  const itemsFor = (row, allowed) => {
    const has = (a) => !allowed || allowed.includes(a);
    const a = [];
    if (onPreview) a.push({ key: "preview", label: "Preview", onClick: () => onPreview(row) });
    if (has("APPROVE")) a.push({ key: "approve", label: "Approve", onClick: () => run(() => learningServices.approve(idOf(row)), "Approved and published.") });
    if (has("REJECT")) a.push({ key: "reject", label: "Reject", danger: true, onClick: () => { setError(null); setReason({ item: row, kind: "reject" }); } });
    if (has("TAKE_DOWN")) a.push({ key: "takedown", label: "Take down", danger: true, onClick: () => { setError(null); setReason({ item: row, kind: "takedown" }); } });
    if (has("RESTORE")) a.push({ key: "restore", label: "Restore", onClick: () => run(() => learningServices.restore(idOf(row)), "Restored.") });
    return a;
  };

  const dialogs = (
    <ReasonModal
      open={!!reason}
      title={reason && reason.kind === "reject" ? "Reject this submission" : "Take this content down"}
      message={reason && reason.kind === "reject" ? "The author sees this reason and can edit and submit again." : "The author is told why. You can restore it later."}
      confirmLabel={reason && reason.kind === "reject" ? "Reject" : "Take down"}
      required
      loading={busy}
      error={error}
      onCancel={() => setReason(null)}
      onConfirm={async (text) => {
        setBusy(true);
        setError(null);
        const id = idOf(reason.item);
        const ok = await run(() => (reason.kind === "reject" ? learningServices.reject(id, text) : learningServices.takeDown(id, text)), reason.kind === "reject" ? "Rejected." : "Taken down.");
        setBusy(false);
        if (ok) setReason(null);
      }}
    />
  );
  return { itemsFor, dialogs, run };
}
