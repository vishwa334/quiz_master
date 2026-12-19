import React, { useCallback, useState } from "react";
import { toast } from "react-toastify";
import { Link } from "react-router-dom";
import Modal from "../ui/Modal";
import Button from "../ui/Button";
import ConfirmModal from "../ui/ConfirmModal";
import quizManageServices from "../../services/quizManageServices";
import { ACTION_LABEL, apiMessage, quizActions } from "../../lib/quizRules";

/** Which builder tab a failed publish check belongs to, and how it reads to a person. */
export const FAILURE_TAB = (key) => {
  if (key === "questions" || key.startsWith("questions[")) return "questions";
  if (["durationMinutes", "endsAt", "startsAt", "passMarks", "pricePaise", "maxAttempts"].includes(key)) return "settings";
  return "details";
};
export const FAILURE_LABEL = {
  questions: "Questions", durationMinutes: "Duration", endsAt: "Exam window", passMarks: "Pass marks", slug: "Link name", visibility: "Visibility", pricePaise: "Price",
};
export const failureLabel = (key) => (key.startsWith("questions[") ? `Question ${key.slice(10, -1)}` : FAILURE_LABEL[key] || key);

/** Every failed publish check (422 QUIZ_NOT_PUBLISHABLE), each with where to fix it. */
export const PublishProblems = ({ failures, quizId, onClose }) => (
  <Modal open title="This quiz cannot be published yet" onClose={onClose} footer={<Button variant="ghost" onClick={onClose}>Close</Button>}>
    <ul className="space-y-qm-2" aria-label="Publish problems">
      {Object.entries(failures || {}).map(([key, msg]) => (
        <li key={key} className="rounded-qm border border-red-200 bg-red-50 p-qm-3 text-sm">
          <span className="font-semibold text-red-900">{failureLabel(key)}: </span>
          <span className="text-red-900">{msg}</span>{" "}
          {quizId != null && <Link to={`/manage/quizzes/${quizId}?tab=${FAILURE_TAB(key)}`} onClick={onClose} className="font-semibold text-qm-primary">Fix it</Link>}
        </li>
      ))}
    </ul>
  </Modal>
);

const CONFIRM = {
  unpublish: { title: "Unpublish this quiz?", message: "It goes back to draft and students can no longer take it until you publish it again.", confirm: "Unpublish" },
  archive: { title: "Archive this quiz?", message: "It is hidden from students. Results are kept. You can restore it later.", confirm: "Archive", danger: true },
};

/**
 * Per-state actions of a quiz (the quiz state machine), with the confirm dialogs and the publish-problems dialog.
 * `onChanged(updatedQuiz, action)` gets the quiz the server returned. `onEdit(quiz)` opens the builder.
 * Returns {itemsFor(quiz) -> ActionMenu items, dialogs, feedback (render it near the top of the page), busy, run}.
 */
export default function useQuizActions({ onChanged, onEdit, onPublishFailed }) {
  const [confirm, setConfirm] = useState(null); // {quiz, action}
  const [problems, setProblems] = useState(null); // {quiz, failures}
  const [busy, setBusy] = useState(false);
  const [message, setMessage] = useState(null); // {tone: "success"|"error", text}: stays on the page until dismissed or the next action

  const run = useCallback(async (action, quiz) => {
    setBusy(true);
    setMessage(null);
    try {
      const updated = action === "duplicate" ? await quizManageServices.duplicate(quiz.id) : await quizManageServices[action](quiz.id);
      const done = action === "duplicate" ? "Copy created as a draft." : `Quiz ${action === "publish" ? "published" : action === "unpublish" ? "unpublished" : action === "archive" ? "archived" : "restored"}.`;
      toast.success(done, { position: "top-center" });
      setMessage({ tone: "success", text: done });
      if (onChanged) onChanged(updated, action);
    } catch (e) {
      const api = e.api || {};
      if (api.status === 422 && api.code === "QUIZ_NOT_PUBLISHABLE") {
        setProblems({ quiz, failures: api.data || {} });
        if (onPublishFailed) onPublishFailed(api.data || {}, quiz);
      } else {
        const text = apiMessage(api);
        toast.error(text, { position: "top-center" });
        setMessage({ tone: "error", text, code: api.code });
      }
    } finally {
      setBusy(false);
      setConfirm(null);
    }
  }, [onChanged, onPublishFailed]);

  const choose = (action, quiz) => {
    if (action === "edit") return onEdit && onEdit(quiz);
    if (CONFIRM[action]) return setConfirm({ quiz, action });
    return run(action, quiz);
  };

  const itemsFor = (quiz) =>
    quizActions(quiz).map((a) => ({
      key: a,
      label: a === "edit" && !quiz.editable ? "View" : ACTION_LABEL[a],
      danger: a === "archive",
      disabled: busy,
      ariaLabel: `${a === "edit" && !quiz.editable ? "View" : ACTION_LABEL[a]} ${quiz.title}`,
      onClick: () => choose(a, quiz),
    }));

  // Shown at the top of the page by the caller, so the outcome (including a refusal such as QUIZ_HAS_ATTEMPTS) is never missed.
  const feedback = message ? (
    <div role={message.tone === "error" ? "alert" : "status"} className={`mb-qm-4 flex items-start justify-between gap-qm-3 rounded-qm border p-qm-3 text-sm font-semibold ${message.tone === "error" ? "border-red-200 bg-red-50 text-red-900" : "border-green-200 bg-green-50 text-green-900"}`}>
      <span>{message.text}{message.code === "PAYOUT_ACCOUNT_REQUIRED" && <> <Link to="/creator/earnings" className="underline">Go to Earnings</Link></>}</span>
      <button type="button" className="underline" onClick={() => setMessage(null)}>Dismiss</button>
    </div>
  ) : null;

  const c = confirm && CONFIRM[confirm.action];
  const dialogs = (
    <>
      <ConfirmModal
        open={!!confirm}
        title={c ? c.title : ""}
        message={c ? c.message : ""}
        confirmLabel={c ? c.confirm : "Confirm"}
        danger={!!(c && c.danger)}
        loading={busy}
        onConfirm={() => run(confirm.action, confirm.quiz)}
        onCancel={() => setConfirm(null)}
      />
      {problems && !onPublishFailed && <PublishProblems failures={problems.failures} quizId={problems.quiz.id} onClose={() => setProblems(null)} />}
    </>
  );
  return { itemsFor, dialogs, feedback, busy, run };
}
