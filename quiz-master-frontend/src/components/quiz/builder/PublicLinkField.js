import React, { useEffect, useState } from "react";
import { toast } from "react-toastify";
import FormField from "../../ui/FormField";
import Button from "../../ui/Button";
import CopyButton from "../../ui/CopyButton";
import useDebounced from "../../../lib/useDebounced";
import { fmtDate } from "../../../lib/format";
import { quizUrl } from "../../../lib/publicQuiz";
import publicQuizServices from "../../../services/publicQuizServices";

const TONE = { checking: "text-qm-muted-text", available: "text-qm-accent-700", current: "text-qm-muted-text", problem: "text-qm-danger" };

/**
 * The shareable link /quiz/{link} of a public quiz (quiz builder, Details tab): live availability check, save, copy.
 * Changing it is allowed once every 30 days; the old link keeps working (the server redirects it).
 */
const PublicLinkField = ({ quiz, savedPublic, onSaved }) => {
  const current = quiz.publicSlug || "";
  const [value, setValue] = useState(current);
  const [check, setCheck] = useState({ slug: "", state: "idle", message: "" });
  const [busy, setBusy] = useState(false);
  const [problem, setProblem] = useState("");
  const wanted = value.trim().toLowerCase();
  const settled = useDebounced(wanted, 400);

  useEffect(() => { setValue(quiz.publicSlug || ""); }, [quiz.publicSlug]);

  useEffect(() => {
    if (!settled || settled === current || !savedPublic) return undefined;
    let alive = true;
    publicQuizServices.slugAvailable(settled, quiz.id)
      .then((r) => alive && setCheck({ slug: settled, state: r.available ? "available" : "problem", message: r.available ? "This link is available." : r.message || "This link is not available." }))
      .catch(() => alive && setCheck({ slug: settled, state: "problem", message: "Could not check the link right now." }));
    return () => { alive = false; };
  }, [settled, current, quiz.id, savedPublic]);

  let status = { state: "idle", message: "" };
  if (wanted && wanted === current) status = { state: "current", message: "This is the current link." };
  else if (wanted && (wanted !== settled || check.slug !== wanted)) status = { state: "checking", message: "Checking if this link is free..." };
  else if (wanted) status = check;

  const locked = quiz.canChangePublicSlug === false;
  const canSave = savedPublic && !locked && wanted && wanted !== current && status.state === "available" && !busy;

  const save = async () => {
    setBusy(true);
    setProblem("");
    try {
      const view = await publicQuizServices.changeSlug(quiz.id, wanted);
      onSaved(view);
      toast.success("Public link saved.", { position: "top-center" });
    } catch (e) {
      const api = e.api || {};
      if (api.code === "SLUG_CHANGE_TOO_SOON") setProblem(`You changed this link recently. You can change it again on ${fmtDate(api.data && api.data.nextChangeAt)}.`);
      else if (api.code === "QUIZ_NOT_PUBLIC") setProblem("Save the quiz as Public first, then set its link.");
      else setProblem((api.fields && api.fields.slug) || api.message || "Could not save the link.");
    } finally {
      setBusy(false);
    }
  };

  return (
    <fieldset className="mb-qm-4 rounded-qm border border-qm-border bg-qm-surface p-qm-4">
      <legend className="px-1 text-sm font-bold">Public link</legend>
      {!savedPublic && <p role="note" className="mb-qm-3 text-sm text-amber-900">Save the quiz as Public to get its link.</p>}
      {current && (
        <div className="mb-qm-3">
          <p className="break-all rounded-qm bg-slate-100 px-qm-3 py-qm-2 text-sm">{quizUrl(current)}</p>
          <div className="mt-qm-2"><CopyButton value={quizUrl(current)} label="Copy link" /></div>
        </div>
      )}
      <FormField
        label="Link name"
        value={value}
        disabled={!savedPublic || locked}
        maxLength={80}
        autoComplete="off"
        autoCapitalize="none"
        spellCheck={false}
        hint="Letters, digits and hyphens. People open it at /quiz/your-link. You can change it once every 30 days."
        onChange={(e) => { setValue(e.target.value.toLowerCase()); setProblem(""); }}
        className="!mb-1"
      />
      <p className={`min-h-[1.25rem] text-sm font-semibold ${TONE[status.state] || ""}`} role="status" aria-live="polite">{status.message}</p>
      {locked && <p role="note" className="mt-qm-2 rounded-qm bg-amber-50 px-qm-3 py-qm-2 text-sm text-amber-900">You changed this link recently. You can change it again on <strong>{fmtDate(quiz.nextPublicSlugChangeAt)}</strong>.</p>}
      {problem && <p role="alert" className="mt-qm-2 rounded-qm bg-red-50 px-qm-3 py-qm-2 font-semibold text-red-900">{problem}</p>}
      {savedPublic && !locked && <Button className="mt-qm-3" size="sm" onClick={save} disabled={!canSave} loading={busy}>Save link</Button>}
    </fieldset>
  );
};
export default PublicLinkField;
