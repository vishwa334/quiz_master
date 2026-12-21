import React, { useState } from "react";
import FormField from "../ui/FormField";
import Button from "../ui/Button";
import quizManageServices from "../../services/quizManageServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";

const MAX = 5;

/** Choose published quizzes to show beside the content. `value` = [{id,title}], `onChange(list)`. */
const RelatedQuizPicker = ({ value, onChange, disabled = false, error }) => {
  const [search, setSearch] = useState("");
  const q = useDebounced(search.trim(), 300);
  const list = useCursorList(quizManageServices.listQuizzes, { status: "PUBLISHED", q }, { limit: 8, enabled: !disabled });
  const chosen = new Set(value.map((v) => v.id));
  const add = (quiz) => chosen.size < MAX && !chosen.has(quiz.id) && onChange([...value, { id: quiz.id, title: quiz.title }]);
  return (
    <fieldset className="mb-qm-4 rounded-qm border border-qm-border p-qm-4" disabled={disabled}>
      <legend className="px-1 text-sm font-semibold">Related quizzes (up to {MAX})</legend>
      <ul className="mb-2 flex flex-wrap gap-2" aria-label="Chosen quizzes">
        {value.map((v) => (
          <li key={v.id} className="inline-flex items-center gap-1 rounded-full bg-indigo-100 px-3 py-1 text-sm font-semibold text-indigo-900">
            {v.title}
            <button type="button" aria-label={`Remove quiz ${v.title}`} className="rounded-full px-1 hover:bg-indigo-200" onClick={() => onChange(value.filter((x) => x.id !== v.id))}>x</button>
          </li>
        ))}
        {value.length === 0 && <li className="text-sm text-qm-muted-text">None chosen.</li>}
      </ul>
      <FormField label="Find a published quiz" type="search" value={search} onChange={(e) => setSearch(e.target.value)} className="!mb-2" />
      <ul className="divide-y divide-qm-border rounded-qm border border-qm-border">
        {list.items.filter((x) => !chosen.has(x.id)).map((x) => (
          <li key={x.id} className="flex items-center justify-between gap-2 px-3 py-2 text-sm">
            <span className="min-w-0 truncate">{x.title}</span>
            <Button size="sm" variant="secondary" disabled={chosen.size >= MAX} aria-label={`Add quiz ${x.title}`} onClick={() => add(x)}>Add</Button>
          </li>
        ))}
        {!list.loading && list.items.length === 0 && <li className="px-3 py-2 text-sm text-qm-muted-text">No published quizzes found.</li>}
      </ul>
      {list.hasMore && <Button className="mt-2" size="sm" variant="ghost" onClick={list.loadMore}>Load more</Button>}
      {error && <p role="alert" className="mt-1 text-sm font-semibold text-qm-danger">{error}</p>}
    </fieldset>
  );
};
export default RelatedQuizPicker;
