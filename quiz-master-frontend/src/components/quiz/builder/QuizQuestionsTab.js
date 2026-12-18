import React, { useState } from "react";
import { toast } from "react-toastify";
import Button from "../../ui/Button";
import Badge from "../../ui/Badge";
import CollectionView from "../../ui/CollectionView";
import QuestionPickerModal from "./QuestionPickerModal";
import QuestionFormModal from "../../question/QuestionFormModal";
import quizManageServices from "../../../services/quizManageServices";
import { apiMessage } from "../../../lib/quizRules";
import { typeLabel } from "../../../lib/questionRules";
import { plural } from "../../../lib/plural";

const clip = (s, n = 100) => (s && s.length > n ? `${s.slice(0, n)}...` : s || "");

/** Local list items are QuizQuestionViews; marksOverride is edited as text. */
export const toItems = (views) => (views || []).map((v) => ({ ...v, override: v.marksOverride != null ? String(v.marksOverride) : "" }));
export const toRequestList = (items) => items.map((i) => ({ questionId: i.questionId, marksOverride: i.override === "" ? null : Number(i.override) }));
export const effectiveMarks = (i) => (i.override !== "" && Number(i.override) > 0 ? Number(i.override) : Number(i.question.marks));

/**
 * Quiz builder, Questions tab: the ordered questions of the quiz. Add from the bank (multi-select), write a new one inline,
 * reorder up/down, override marks for this quiz, remove. One "Save questions" writes the whole list.
 * Publish failures for a question (`failures["questions[<id>]"]`) show next to that question.
 */
const QuizQuestionsTab = ({ quizId, items, setItems, dirty, onSaved, locked, lockedReason, kind, failures = {} }) => {
  const [picker, setPicker] = useState(false);
  const [creating, setCreating] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState(null);

  const move = (i, d) => setItems((old) => {
    const next = [...old];
    const j = i + d;
    if (j < 0 || j >= next.length) return old;
    [next[i], next[j]] = [next[j], next[i]];
    return next;
  });
  const patch = (i, p) => setItems((old) => old.map((it, idx) => (idx === i ? { ...it, ...p } : it)));
  const remove = (i) => setItems((old) => old.filter((_, idx) => idx !== i));
  const addPicked = (qs) => {
    setItems((old) => [...old, ...qs.map((qn) => ({ position: 0, questionId: qn.id, marksOverride: null, effectiveMarks: qn.marks, question: qn, override: "" }))]);
    setPicker(false);
  };

  const save = async () => {
    setSaving(true);
    setError(null);
    try {
      const saved = await quizManageServices.setQuizQuestions(quizId, toRequestList(items));
      toast.success("Questions saved.", { position: "top-center" });
      onSaved(toItems(saved));
    } catch (e) {
      setError(apiMessage(e.api, "Could not save the questions."));
    } finally {
      setSaving(false);
    }
  };

  const createInline = async (body) => {
    const view = await quizManageServices.addNewQuestion(quizId, body);
    setItems((old) => [...old, ...toItems([view])]);
    setCreating(false);
    toast.success("Question added to the quiz.", { position: "top-center" });
  };

  const total = items.reduce((s, i) => s + (Number.isFinite(effectiveMarks(i)) ? effectiveMarks(i) : 0), 0);
  const columns = [
    {
      key: "question", header: "Question",
      render: (it) => {
        const failure = failures[`questions[${it.questionId}]`];
        return (
          <div>
            <span className="font-semibold">{items.indexOf(it) + 1}. {clip(it.question.content)}</span>
            {failure && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{failure}</p>}
          </div>
        );
      },
    },
    { key: "type", header: "Type", render: (it) => <Badge tone="primary">{typeLabel(it.question.type)}</Badge> },
    {
      key: "marks", header: "Marks in this quiz",
      render: (it) => {
        const idx = items.indexOf(it);
        return locked ? (
          <span>{plural(effectiveMarks(it), "mark")}</span>
        ) : (
          <label className="inline-flex items-center gap-2">
            <span className="sr-only">Marks for question {idx + 1}</span>
            <input
              inputMode="decimal"
              className="w-20 rounded-qm border border-slate-400 px-2 py-1"
              aria-label={`Marks for question ${idx + 1}`}
              placeholder={String(it.question.marks)}
              value={it.override}
              onChange={(e) => patch(idx, { override: e.target.value })}
            />
            <span className="text-sm text-qm-muted-text">(bank: {String(it.question.marks)})</span>
          </label>
        );
      },
    },
    ...(locked ? [] : [{
      key: "actions", header: "Order",
      render: (it) => {
        const idx = items.indexOf(it);
        return (
          <div className="flex flex-wrap gap-1">
            <Button size="sm" variant="secondary" aria-label={`Move question ${idx + 1} up`} disabled={idx === 0} onClick={() => move(idx, -1)}>Up</Button>
            <Button size="sm" variant="secondary" aria-label={`Move question ${idx + 1} down`} disabled={idx === items.length - 1} onClick={() => move(idx, 1)}>Down</Button>
            <Button size="sm" variant="ghost" aria-label={`Remove question ${idx + 1}`} onClick={() => remove(idx)}>Remove</Button>
          </div>
        );
      },
    }]),
  ];

  return (
    <div>
      {failures.questions && <p role="alert" className="mb-qm-3 rounded-qm border border-red-200 bg-red-50 p-qm-3 font-semibold text-red-900">{failures.questions}</p>}
      {locked && <p role="status" className="mb-qm-3 rounded-qm bg-amber-50 p-qm-3 text-sm text-amber-900">{lockedReason}</p>}
      <div className="mb-qm-4 flex flex-wrap items-center gap-qm-2">
        {!locked && <Button onClick={() => setPicker(true)}>Add from question bank</Button>}
        {!locked && <Button variant="secondary" onClick={() => setCreating(true)}>New question</Button>}
        <span className="ml-auto text-sm font-semibold text-qm-muted-text" aria-live="polite">{plural(items.length, "question")} - {plural(total, "mark")} in total</span>
      </div>
      <CollectionView
        storageKey="quiz-questions"
        caption="Questions in this quiz"
        columns={columns}
        items={items}
        getKey={(it) => it.questionId}
        emptyTitle="No questions yet"
        emptyText={locked ? "This quiz has no questions." : "Add questions from your bank, or write a new one."}
      />
      {error && <p role="alert" className="mt-qm-3 font-semibold text-qm-danger">{error}</p>}
      {!locked && (
        <div className="mt-qm-4 flex items-center gap-qm-3">
          <Button onClick={save} loading={saving} disabled={!dirty}>Save questions</Button>
          {dirty && <span className="text-sm font-semibold text-amber-800" role="status">Unsaved changes</span>}
        </div>
      )}
      <QuestionPickerModal open={picker} onClose={() => setPicker(false)} onAdd={addPicked} existingIds={new Set(items.map((i) => i.questionId))} />
      <QuestionFormModal open={creating} kind={kind} onClose={() => setCreating(false)} onSubmit={createInline} submitLabel="Add to quiz" title="New question for this quiz" />
    </div>
  );
};
export default QuizQuestionsTab;
