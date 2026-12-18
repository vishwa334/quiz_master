import React, { useEffect, useRef, useState } from "react";
import CollectionView from "../ui/CollectionView";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import Badge from "../ui/Badge";
import StatusBadge from "../ui/StatusBadge";
import ActionMenu from "../ui/ActionMenu";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useCategoryOptions from "../../lib/useCategoryOptions";
import quizManageServices from "../../services/quizManageServices";
import { QUESTION_TYPES, typeLabel } from "../../lib/questionRules";
import { plural } from "../../lib/plural";

const clip = (s, n = 110) => (s && s.length > n ? `${s.slice(0, n)}...` : s || "");

/** The filter values the bank list sends (also used by the CSV export so it exports what is on screen). */
export const bankParams = (f) => ({ type: f.type, categoryId: f.categoryId, q: f.q, status: f.status, mine: f.mine ? "true" : "" });

/**
 * Cursor-paged Grid/Table list of the question bank with filters. Two uses:
 *  - bank page: `rowActions(question)` gives the ActionMenu items;
 *  - picker: `selectable` shows a checkbox per row (`selected` Set of ids, `onToggle`), `disabledIds` cannot be picked.
 * `refreshKey` reloads the list from the first page when it changes. `onFilters` reports the current filters.
 */
const QuestionBank = ({ storageKey = "question-bank", selectable = false, selected, onToggle, disabledIds, rowActions, refreshKey, onFilters, defaultStatus = "ACTIVE", onOpen }) => {
  const [type, setType] = useState("");
  const [categoryId, setCategoryId] = useState("");
  const [status, setStatus] = useState(defaultStatus);
  const [search, setSearch] = useState("");
  const [mine, setMine] = useState(false);
  const q = useDebounced(search, 300);
  const categories = useCategoryOptions();
  const filters = { type, categoryId, status, q, mine };
  const list = useCursorList(quizManageServices.listQuestions, bankParams(filters), { limit: 20 });

  const reportRef = useRef(onFilters);
  reportRef.current = onFilters;
  const key = JSON.stringify(filters);
  useEffect(() => { if (reportRef.current) reportRef.current(JSON.parse(key)); }, [key]);
  const first = useRef(true);
  useEffect(() => {
    if (first.current) { first.current = false; return; }
    list.reload();
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [refreshKey]);

  const isDisabled = (qn) => !!(disabledIds && disabledIds.has(qn.id));
  const columns = [
    ...(selectable ? [{
      key: "select", header: <span className="sr-only">Select</span>,
      render: (qn) => (
        <input type="checkbox" className="h-5 w-5" aria-label={`Select question ${qn.id}`} disabled={isDisabled(qn)} checked={isDisabled(qn) || !!(selected && selected.has(qn.id))} onChange={() => onToggle(qn)} />
      ),
    }] : []),
    {
      key: "content", header: "Question",
      render: (qn) => (onOpen ? <button type="button" onClick={() => onOpen(qn)} className="text-left font-semibold text-qm-primary">{clip(qn.content)}</button> : <span className="font-semibold">{clip(qn.content)}</span>),
    },
    { key: "type", header: "Type", render: (qn) => <Badge tone="primary">{typeLabel(qn.type)}</Badge> },
    { key: "marks", header: "Marks", render: (qn) => plural(qn.marks, "mark") },
    { key: "category", header: "Category", render: (qn) => qn.categoryTitle || "-" },
    { key: "status", header: "Status", render: (qn) => (isDisabled(qn) ? <Badge>Already added</Badge> : <StatusBadge status={qn.status} />) },
    ...(selectable ? [] : [{ key: "used", header: "Used in", render: (qn) => (qn.quizCount ? plural(qn.quizCount, "quiz", "quizzes") : "Not used") }]),
    { key: "author", header: "Author", render: (qn) => qn.createdByName || "-" },
    ...(rowActions ? [{ key: "actions", header: "Actions", render: (qn) => <ActionMenu label={`Actions for question ${qn.id}`} actions={rowActions(qn)} /> }] : []),
  ];

  return (
    <div>
      <FilterBar label="Filter questions">
        <FormField className="!mb-0" label="Search" type="search" placeholder="Words in the question" value={search} onChange={(e) => setSearch(e.target.value)} />
        <FormField as="select" className="!mb-0" label="Type" value={type} onChange={(e) => setType(e.target.value)}>
          <option value="">All types</option>
          {QUESTION_TYPES.map((t) => <option key={t.value} value={t.value}>{t.label}</option>)}
        </FormField>
        <FormField as="select" className="!mb-0" label="Category" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
          <option value="">All categories</option>
          {categories.options.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
        </FormField>
        {!selectable && (
          <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
            <option value="ACTIVE">Active</option>
            <option value="ARCHIVED">Archived</option>
            <option value="">All</option>
          </FormField>
        )}
        <label className="mb-1 inline-flex items-center gap-2 text-sm font-semibold">
          <input type="checkbox" className="h-4 w-4" checked={mine} onChange={(e) => setMine(e.target.checked)} /> Only mine
        </label>
      </FilterBar>
      <CollectionView
        storageKey={storageKey}
        defaultView="table"
        caption="Questions"
        columns={columns}
        items={list.items}
        getKey={(qn) => qn.id}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No questions found"
        emptyText="Add a question, import a CSV file, or change the filters."
      />
    </div>
  );
};
export default QuestionBank;
