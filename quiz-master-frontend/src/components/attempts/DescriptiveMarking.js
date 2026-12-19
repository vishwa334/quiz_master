import React, { useState } from "react";
import { toast } from "react-toastify";
import Button from "../ui/Button";
import FormField from "../ui/FormField";
import attemptServices from "../../services/attemptServices";
import { validateComment, validateMarks } from "../../lib/attemptRules";

/** Marks (0 to the question's marks) and an optional comment for one written answer. Saves to the server, then hands back the updated attempt. */
const DescriptiveMarking = ({ attemptId, answer, disabled = false, onSaved }) => {
  const [marks, setMarks] = useState(answer.awardedMarks != null ? String(Number(answer.awardedMarks)) : "");
  const [comment, setComment] = useState(answer.evaluatorComment || "");
  const [errors, setErrors] = useState({});
  const [saving, setSaving] = useState(false);
  const id = `mark-${answer.questionId}`;

  const save = async () => {
    const e = { marks: validateMarks(marks, answer.marks), comment: validateComment(comment) };
    Object.keys(e).forEach((k) => !e[k] && delete e[k]);
    setErrors(e);
    if (Object.keys(e).length) return;
    setSaving(true);
    try {
      const detail = await attemptServices.evaluate(attemptId, answer.questionId, { awardedMarks: Number(marks), comment: comment.trim() || null });
      toast.success("Marks saved.", { position: "top-center" });
      if (onSaved) onSaved(detail);
    } catch (err) {
      const api = err.api || {};
      setErrors({ marks: (api.fields && api.fields.awardedMarks) || undefined, form: (api.fields && Object.keys(api.fields).length) ? undefined : api.message || "Could not save the marks." });
    } finally {
      setSaving(false);
    }
  };

  return (
    <form className="mt-qm-4 rounded-qm border border-indigo-200 bg-indigo-50/50 p-qm-4" onSubmit={(ev) => { ev.preventDefault(); save(); }} aria-label={`Marking for question ${answer.position}`}>
      <div className="grid gap-x-qm-4 sm:grid-cols-[10rem_1fr]">
        <FormField id={`${id}-marks`} label={`Marks (0 to ${Number(answer.marks)})`} inputMode="decimal" value={marks} disabled={disabled} error={errors.marks} onChange={(e) => setMarks(e.target.value)} />
        <FormField id={`${id}-comment`} as="textarea" rows={2} label="Comment for the student (optional)" value={comment} disabled={disabled} error={errors.comment} onChange={(e) => setComment(e.target.value)} />
      </div>
      {errors.form && <p role="alert" className="mb-qm-2 font-semibold text-qm-danger">{errors.form}</p>}
      {!disabled && <Button type="submit" loading={saving}>Save marks</Button>}
    </form>
  );
};
export default DescriptiveMarking;
