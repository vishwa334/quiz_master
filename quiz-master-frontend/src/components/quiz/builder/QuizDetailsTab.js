import React from "react";
import FormField from "../../ui/FormField";
import PublicLinkField from "./PublicLinkField";
import { allowedVisibility, VISIBILITY_LABEL } from "../../../lib/quizRules";

/** Quiz builder, Details tab: what the quiz is and who can see it. `errors` = client and server field problems keyed by field. */
const QuizDetailsTab = ({ form, set, errors, categories, kind, disabled, quiz, onQuizChanged }) => (
  <div className="max-w-3xl">
    <FormField label="Title" required value={form.title} disabled={disabled} error={errors.title} onChange={(e) => set({ title: e.target.value })} maxLength={400} />
    <FormField label="Link name" value={form.slug} disabled={disabled} error={errors.slug} hint="Lower-case letters, digits and hyphens. Leave empty to make one from the title."
      onChange={(e) => set({ slug: e.target.value.toLowerCase() })} maxLength={100} autoCapitalize="none" />
    <FormField as="textarea" rows={3} label="Description" value={form.description} disabled={disabled} error={errors.description} onChange={(e) => set({ description: e.target.value })} />
    <FormField as="textarea" rows={4} label="Instructions for students" value={form.instructions} disabled={disabled} error={errors.instructions} hint="Shown before the exam starts. Plain text."
      onChange={(e) => set({ instructions: e.target.value })} />
    <div className="grid gap-x-qm-4 sm:grid-cols-2">
      <FormField as="select" label="Category" value={form.categoryId} disabled={disabled} error={errors.categoryId} onChange={(e) => set({ categoryId: e.target.value })}>
        <option value="">No category</option>
        {categories.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
      </FormField>
      <FormField as="select" label="Difficulty" value={form.difficulty} disabled={disabled} error={errors.difficulty} onChange={(e) => set({ difficulty: e.target.value })}>
        <option value="">Not set</option>
        <option value="EASY">Easy</option>
        <option value="MEDIUM">Medium</option>
        <option value="HARD">Hard</option>
      </FormField>
    </div>
    <FormField as="select" label="Who can take it" required value={form.visibility} disabled={disabled} error={errors.visibility}
      hint={kind === "COLLEGE" ? "College quizzes are given to departments or students on the Assign tab." : undefined}
      onChange={(e) => set({ visibility: e.target.value })}>
      {allowedVisibility(kind).map((v) => <option key={v} value={v}>{VISIBILITY_LABEL[v]}</option>)}
    </FormField>
    {form.visibility === "PUBLIC" && quiz && !disabled && onQuizChanged && (
      <PublicLinkField quiz={quiz} savedPublic={quiz.visibility === "PUBLIC"} onSaved={onQuizChanged} />
    )}
  </div>
);
export default QuizDetailsTab;
