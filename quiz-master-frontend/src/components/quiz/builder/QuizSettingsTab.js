import React from "react";
import FormField from "../../ui/FormField";
import { mayCharge } from "../../../lib/quizRules";
import { REVIEW_MODES } from "../../../lib/resultRules";

const Check = ({ id, label, hint, checked, disabled, onChange }) => (
  <label htmlFor={id} className="mb-qm-3 flex items-start gap-3">
    <input id={id} type="checkbox" className="mt-1 h-5 w-5" checked={checked} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />
    <span><span className="font-semibold">{label}</span>{hint && <span className="block text-sm text-qm-muted-text">{hint}</span>}</span>
  </label>
);

/** Quiz builder, Settings tab: time, exam window, attempts, marking, shuffling and price. */
const QuizSettingsTab = ({ form, set, errors, kind, disabled }) => (
  <div className="max-w-3xl">
    <div className="grid gap-x-qm-4 sm:grid-cols-2">
      <FormField label="Duration (minutes)" inputMode="numeric" value={form.durationMinutes} disabled={disabled} error={errors.durationMinutes} hint="1 to 600. Required to publish." onChange={(e) => set({ durationMinutes: e.target.value })} />
      <FormField label="Attempts allowed" inputMode="numeric" value={form.maxAttempts} disabled={disabled} error={errors.maxAttempts} hint="Leave empty for unlimited." onChange={(e) => set({ maxAttempts: e.target.value })} />
      <FormField label="Opens at" type="datetime-local" value={form.startsAt} disabled={disabled} error={errors.startsAt} hint="Leave empty to open as soon as it is published." onChange={(e) => set({ startsAt: e.target.value })} />
      <FormField label="Closes at" type="datetime-local" value={form.endsAt} disabled={disabled} error={errors.endsAt} hint="Leave empty for no end." onChange={(e) => set({ endsAt: e.target.value })} />
      <FormField label="Pass marks" inputMode="decimal" value={form.passMarks} disabled={disabled} error={errors.passMarks} hint="Cannot be more than the total marks." onChange={(e) => set({ passMarks: e.target.value })} />
      {mayCharge(kind) && (
        <FormField label="Price (INR)" inputMode="decimal" value={form.price} disabled={disabled} error={errors.pricePaise} hint="0 or empty means free. To publish a paid quiz you need a connected payout account (see Earnings)." onChange={(e) => set({ price: e.target.value })} />
      )}
    </div>
    <fieldset className="mt-qm-2">
      <legend className="mb-qm-2 text-sm font-semibold">Marking and order</legend>
      <Check id="qz-neg" label="Negative marking" hint="Wrong answers lose the question's negative marks." checked={form.negativeMarking} disabled={disabled} onChange={(v) => set({ negativeMarking: v })} />
      <Check id="qz-shq" label="Shuffle questions" checked={form.shuffleQuestions} disabled={disabled} onChange={(v) => set({ shuffleQuestions: v })} />
      <Check id="qz-sho" label="Shuffle options" checked={form.shuffleOptions} disabled={disabled} onChange={(v) => set({ shuffleOptions: v })} />
    </fieldset>
    <fieldset className="mt-qm-2">
      <legend className="mb-qm-2 text-sm font-semibold">Results</legend>
      <Check id="qz-hold" label="Hold results until I publish" hint="Students see their score only after you publish it. Quizzes with written answers always wait for you." checked={!!form.holdResults} disabled={disabled} onChange={(v) => set({ holdResults: v })} />
      <Check id="qz-grades" label="Show grades" hint="Shows the grade letter (A+, A, B...) on result cards. Pass or Fail still follows the pass marks." checked={form.showGrades !== false} disabled={disabled} onChange={(v) => set({ showGrades: v })} />
      <FormField as="select" label="Answer review after results" value={form.reviewMode || "FULL"} disabled={disabled} hint="What a student may review once their result is published." onChange={(e) => set({ reviewMode: e.target.value })}>
        {REVIEW_MODES.map((m) => <option key={m.value} value={m.value}>{m.label}</option>)}
      </FormField>
    </fieldset>
  </div>
);
export default QuizSettingsTab;
