import React, { useEffect, useMemo, useState } from "react";
import FormField from "../ui/FormField";
import Button from "../ui/Button";
import MediaLibraryModal from "../site/MediaLibraryModal";
import creatorServices from "../../services/creatorServices";
import siteContentServices from "../../services/siteContentServices";
import {
  QUESTION_TYPES, MAX_ACCEPTED, MAX_OPTIONS, MIN_OPTIONS, changeType, draftFromQuestion, emptyQuestion, hasOptions,
  toQuestionRequest, validateQuestion,
} from "../../lib/questionRules";

const MEDIA = {
  PLATFORM: { listMedia: siteContentServices.listMedia, uploadMedia: siteContentServices.uploadMedia },
  CREATOR: { listMedia: creatorServices.listMedia, uploadMedia: creatorServices.uploadMedia },
};

/**
 * One form for all five question types, with live validation (the same rules as the server) and the server's field
 * errors on top. `initial` is a QuestionView (edit) or null (new). `readOnly` shows the question without editing.
 * `kind`: PLATFORM | COLLEGE | CREATOR (images come from the person's own media library; colleges have none yet).
 * onSubmit(requestBody) must return a promise; its failure's `error.api.fields` are shown next to the fields.
 */
const QuestionEditor = ({ initial = null, kind = "COLLEGE", categories = [], onSubmit, onCancel, submitLabel = "Save question", readOnly = false, defaultType = "SINGLE_CHOICE" }) => {
  const [draft, setDraft] = useState(() => (initial ? draftFromQuestion(initial) : emptyQuestion(defaultType)));
  const [touched, setTouched] = useState({});
  const [submitted, setSubmitted] = useState(false);
  const [saving, setSaving] = useState(false);
  const [server, setServer] = useState({});
  const [formError, setFormError] = useState(null);
  const [pickImage, setPickImage] = useState(false);
  const media = MEDIA[kind];

  useEffect(() => {
    setDraft(initial ? draftFromQuestion(initial) : emptyQuestion(defaultType));
    setTouched({});
    setSubmitted(false);
    setServer({});
  }, [initial, defaultType]);

  const errors = useMemo(() => validateQuestion(draft), [draft]);
  const touch = (...keys) => setTouched((t) => keys.reduce((a, k) => ({ ...a, [k]: true }), { ...t }));
  const set = (patch, ...keys) => {
    setDraft((d) => ({ ...d, ...patch }));
    touch(...keys);
    setServer({});
  };
  const shown = (key) => ((submitted || touched[key]) ? errors[key] || server[key] : server[key]);

  const setOption = (i, patch) => {
    setDraft((d) => {
      let options = d.options.map((o, idx) => (idx === i ? { ...o, ...patch } : o));
      if (patch.correct && d.type !== "MULTIPLE_CHOICE") options = options.map((o, idx) => ({ ...o, correct: idx === i }));
      return { ...d, options };
    });
    touch(`options[${i}].text`, "options");
    setServer({});
  };
  const addOption = () => { setDraft((d) => ({ ...d, options: [...d.options, { text: "", correct: false }] })); touch("options"); };
  const removeOption = (i) => { setDraft((d) => ({ ...d, options: d.options.filter((_, idx) => idx !== i) })); touch("options"); };
  const setAnswer = (i, patch) => {
    setDraft((d) => ({ ...d, acceptedAnswers: d.acceptedAnswers.map((a, idx) => (idx === i ? { ...a, ...patch } : a)) }));
    touch(`acceptedAnswers[${i}].answer`, "acceptedAnswers");
    setServer({});
  };

  const submit = async (e) => {
    e.preventDefault();
    setSubmitted(true);
    setFormError(null);
    if (Object.keys(errors).length > 0) return;
    setSaving(true);
    try {
      await onSubmit(toQuestionRequest(draft), draft);
    } catch (err) {
      const api = (err && err.api) || {};
      setServer(api.fields || {});
      setFormError(Object.keys(api.fields || {}).length ? "Fix the highlighted fields." : api.message || "Could not save the question.");
    } finally {
      setSaving(false);
    }
  };

  const type = draft.type;
  const single = type === "SINGLE_CHOICE" || type === "TRUE_FALSE";
  const inputClass = "block w-full rounded-qm border bg-qm-surface px-3 py-2 text-qm-text";
  const dis = readOnly;

  return (
    <form onSubmit={submit} noValidate aria-label="Question editor">
      <FormField as="select" label="Question type" value={type} disabled={dis} onChange={(e) => setDraft((d) => changeType(d, e.target.value))}
        hint={(QUESTION_TYPES.find((t) => t.value === type) || {}).hint}>
        {QUESTION_TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
      </FormField>

      <FormField as="textarea" rows={3} label="Question" required disabled={dis} value={draft.content} error={shown("content")}
        onChange={(e) => set({ content: e.target.value }, "content")} onBlur={() => touch("content")} />

      {hasOptions(type) && (
        <fieldset className="mb-qm-4" aria-describedby={shown("options") ? "qe-options-err" : undefined}>
          <legend className="mb-1 text-sm font-semibold">
            Options <span className="font-normal text-qm-muted-text">({single ? "choose the correct one" : "tick every correct one"})</span>
          </legend>
          <ul className="space-y-qm-2">
            {draft.options.map((o, i) => (
              <li key={i} className="flex items-start gap-qm-2">
                <input
                  type={single ? "radio" : "checkbox"}
                  name="correct-option"
                  className="mt-3 h-5 w-5"
                  checked={o.correct}
                  disabled={dis}
                  aria-label={`Option ${i + 1} is correct`}
                  onChange={(e) => setOption(i, { correct: e.target.checked })}
                />
                <div className="min-w-0 flex-1">
                  <input
                    className={`${inputClass} ${shown(`options[${i}].text`) ? "border-qm-danger" : "border-slate-400"}`}
                    aria-label={`Option ${i + 1} text`}
                    aria-invalid={shown(`options[${i}].text`) ? "true" : undefined}
                    value={o.text}
                    readOnly={dis || type === "TRUE_FALSE"}
                    onChange={(e) => setOption(i, { text: e.target.value })}
                    onBlur={() => touch(`options[${i}].text`)}
                  />
                  {shown(`options[${i}].text`) && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{shown(`options[${i}].text`)}</p>}
                </div>
                {type !== "TRUE_FALSE" && !dis && (
                  <Button variant="ghost" size="sm" aria-label={`Remove option ${i + 1}`} disabled={draft.options.length <= MIN_OPTIONS} onClick={() => removeOption(i)}>Remove</Button>
                )}
              </li>
            ))}
          </ul>
          {type !== "TRUE_FALSE" && !dis && (
            <Button variant="secondary" size="sm" className="mt-qm-2" disabled={draft.options.length >= MAX_OPTIONS} onClick={addOption}>Add option</Button>
          )}
          {shown("options") && <p id="qe-options-err" role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{shown("options")}</p>}
        </fieldset>
      )}

      {type === "SHORT_ANSWER" && (
        <fieldset className="mb-qm-4">
          <legend className="mb-1 text-sm font-semibold">Accepted answers <span className="font-normal text-qm-muted-text">(a typed answer matching any of these scores the marks)</span></legend>
          <ul className="space-y-qm-2">
            {draft.acceptedAnswers.map((a, i) => (
              <li key={i} className="flex flex-wrap items-start gap-qm-2">
                <div className="min-w-[12rem] flex-1">
                  <input
                    className={`${inputClass} ${shown(`acceptedAnswers[${i}].answer`) ? "border-qm-danger" : "border-slate-400"}`}
                    aria-label={`Accepted answer ${i + 1}`}
                    value={a.answer}
                    readOnly={dis}
                    onChange={(e) => setAnswer(i, { answer: e.target.value })}
                    onBlur={() => touch(`acceptedAnswers[${i}].answer`)}
                  />
                  {shown(`acceptedAnswers[${i}].answer`) && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{shown(`acceptedAnswers[${i}].answer`)}</p>}
                </div>
                <label className="mt-2 inline-flex items-center gap-2 text-sm">
                  <input type="checkbox" className="h-4 w-4" checked={a.caseSensitive} disabled={dis} onChange={(e) => setAnswer(i, { caseSensitive: e.target.checked })} /> Match case
                </label>
                {!dis && <Button variant="ghost" size="sm" aria-label={`Remove accepted answer ${i + 1}`} disabled={draft.acceptedAnswers.length <= 1}
                  onClick={() => set({ acceptedAnswers: draft.acceptedAnswers.filter((_, idx) => idx !== i) }, "acceptedAnswers")}>Remove</Button>}
              </li>
            ))}
          </ul>
          {!dis && <Button variant="secondary" size="sm" className="mt-qm-2" disabled={draft.acceptedAnswers.length >= MAX_ACCEPTED}
            onClick={() => set({ acceptedAnswers: [...draft.acceptedAnswers, { answer: "", caseSensitive: false }] }, "acceptedAnswers")}>Add accepted answer</Button>}
          {shown("acceptedAnswers") && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{shown("acceptedAnswers")}</p>}
        </fieldset>
      )}

      {type === "DESCRIPTIVE" && <p className="mb-qm-4 rounded-qm bg-slate-100 p-qm-3 text-sm text-qm-muted-text">Students type a long answer. It has no options and is marked by a teacher.</p>}

      <div className="grid gap-x-qm-4 sm:grid-cols-2">
        <FormField label="Marks" required inputMode="decimal" disabled={dis} value={draft.marks} error={shown("marks")} onChange={(e) => set({ marks: e.target.value }, "marks")} onBlur={() => touch("marks")} />
        <FormField label="Negative marks" inputMode="decimal" disabled={dis} value={draft.negativeMarks} error={shown("negativeMarks")} hint="Taken off for a wrong answer when the quiz uses negative marking."
          onChange={(e) => set({ negativeMarks: e.target.value }, "negativeMarks")} onBlur={() => touch("negativeMarks")} />
      </div>
      <FormField as="select" label="Category" value={draft.categoryId} disabled={dis} onChange={(e) => set({ categoryId: e.target.value }, "categoryId")}>
        <option value="">No category</option>
        {categories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
      </FormField>
      <FormField as="textarea" rows={2} label="Explanation (shown after the exam)" disabled={dis} value={draft.explanation} error={shown("explanation")} onChange={(e) => set({ explanation: e.target.value }, "explanation")} />

      {media && (
        <div className="mb-qm-4">
          <p className="mb-1 text-sm font-semibold">Image</p>
          {draft.imageKey ? (
            <p className="flex flex-wrap items-center gap-qm-2 text-sm">
              <span className="rounded-full bg-teal-100 px-2.5 py-0.5 font-semibold text-teal-900">Image attached</span>
              {!dis && <Button variant="ghost" size="sm" onClick={() => setPickImage(true)}>Change</Button>}
              {!dis && <Button variant="ghost" size="sm" onClick={() => set({ imageKey: "" }, "imageKey")}>Remove image</Button>}
            </p>
          ) : (
            !dis && <Button variant="secondary" size="sm" onClick={() => setPickImage(true)}>Add image from my media</Button>
          )}
          {shown("imageKey") && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{shown("imageKey")}</p>}
          <MediaLibraryModal
            open={pickImage}
            onClose={() => setPickImage(false)}
            onSelect={(key) => { set({ imageKey: key }, "imageKey"); setPickImage(false); }}
            listMedia={media.listMedia}
            uploadMedia={media.uploadMedia}
            title="My images"
            emptyText="Upload an image to use it in a question."
          />
        </div>
      )}

      {formError && <p role="alert" className="mb-qm-3 font-semibold text-qm-danger">{formError}</p>}
      {!readOnly && (
        <div className="flex justify-end gap-qm-2">
          {onCancel && <Button variant="ghost" onClick={onCancel}>Cancel</Button>}
          <Button type="submit" loading={saving}>{submitLabel}</Button>
        </div>
      )}
    </form>
  );
};
export default QuestionEditor;
