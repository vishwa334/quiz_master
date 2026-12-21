import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import CollectionView from "../ui/CollectionView";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import ActionMenu from "../ui/ActionMenu";
import StatusBadge from "../ui/StatusBadge";
import Badge from "../ui/Badge";
import QuizCard from "../ui/QuizCard";
import Button from "../ui/Button";
import useQuizActions from "./QuizActions";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import useCategoryOptions from "../../lib/useCategoryOptions";
import { fmtDate, fmtDateTime } from "../../lib/format";
import { plural } from "../../lib/plural";
import { STATUS_OPTIONS, VISIBILITY_LABEL } from "../../lib/quizRules";

/** A quiz of the staff API as the shape QuizCard reads. */
export const cardQuiz = (v) => ({
  quizId: v.id, title: v.title, description: v.description, category: v.categoryTitle ? { title: v.categoryTitle } : null,
  numOfQuestions: v.questionCount, maxMarks: v.totalMarks, durationMinutes: v.durationMinutes,
});

const OWNER_TYPE = { PLATFORM: "Platform", COLLEGE: "College", INDIVIDUAL: "Creator" };
const windowText = (v) => (v.startsAt || v.endsAt ? `${v.startsAt ? fmtDateTime(v.startsAt) : "any time"} to ${v.endsAt ? fmtDateTime(v.endsAt) : "no end"}` : "Always open");

/**
 * Cursor-paged Grid/Table list of quizzes for staff, with filters, status badges and the per-state actions.
 * `fetcher(params)` returns {items,nextCursor}. `readOnly` (platform "All quizzes") hides the actions and shows the owner.
 */
const StaffQuizList = ({ fetcher, storageKey = "staff-quizzes", readOnly = false, showOwner = false, showMine = true, emptyAction }) => {
  const navigate = useNavigate();
  const [status, setStatus] = useState("");
  const [visibility, setVisibility] = useState("");
  const [categoryId, setCategoryId] = useState("");
  const [search, setSearch] = useState("");
  const [mine, setMine] = useState(false);
  const q = useDebounced(search, 300);
  const categories = useCategoryOptions();
  const list = useCursorList(fetcher, { status, visibility: readOnly ? "" : visibility, categoryId: readOnly ? "" : categoryId, q, mine: mine ? "true" : "" }, { limit: 20 });

  const { itemsFor, dialogs, feedback } = useQuizActions({
    onEdit: (quiz) => navigate(`/manage/quizzes/${quiz.id}`),
    onChanged: (updated, action) => (action === "duplicate" ? navigate(`/manage/quizzes/${updated.id}`) : list.reload()),
  });

  const openTo = (v) => (readOnly ? undefined : `/manage/quizzes/${v.id}`);
  const columns = [
    { key: "title", header: "Quiz", render: (v) => (openTo(v) ? <a href={openTo(v)} onClick={(e) => { e.preventDefault(); navigate(openTo(v)); }} className="font-semibold text-qm-primary">{v.title}</a> : <span className="font-semibold">{v.title}</span>) },
    { key: "status", header: "Status", render: (v) => <StatusBadge status={v.status} /> },
    { key: "visibility", header: "Visibility", render: (v) => VISIBILITY_LABEL[v.visibility] || v.visibility },
    ...(showOwner ? [{ key: "owner", header: "Owner", render: (v) => <span>{v.ownerName} <Badge>{OWNER_TYPE[v.ownerType] || v.ownerType}</Badge></span> }] : []),
    { key: "category", header: "Category", render: (v) => v.categoryTitle || "-" },
    { key: "questions", header: "Questions", render: (v) => plural(v.questionCount, "question") },
    { key: "duration", header: "Duration", render: (v) => (v.durationMinutes ? plural(v.durationMinutes, "minute") : "-") },
    { key: "window", header: "Exam window", render: windowText },
    { key: "updated", header: "Updated", render: (v) => fmtDate(v.updatedAt) },
    ...(readOnly ? [] : [{ key: "actions", header: "Actions", render: (v) => <ActionMenu label={`Actions for ${v.title}`} actions={itemsFor(v)} /> }]),
  ];

  return (
    <div>
      {feedback}
      <FilterBar label="Filter quizzes">
        <FormField className="!mb-0" label="Search" type="search" placeholder="Title" value={search} onChange={(e) => setSearch(e.target.value)} />
        <FormField as="select" className="!mb-0" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
          <option value="">All statuses</option>
          {STATUS_OPTIONS.map((s) => <option key={s} value={s}>{s.charAt(0) + s.slice(1).toLowerCase()}</option>)}
        </FormField>
        {!readOnly && (
          <FormField as="select" className="!mb-0" label="Visibility" value={visibility} onChange={(e) => setVisibility(e.target.value)}>
            <option value="">All visibilities</option>
            {Object.entries(VISIBILITY_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
          </FormField>
        )}
        {!readOnly && (
          <FormField as="select" className="!mb-0" label="Category" value={categoryId} onChange={(e) => setCategoryId(e.target.value)}>
            <option value="">All categories</option>
            {categories.options.map((c) => <option key={c.id} value={c.id}>{c.label}</option>)}
          </FormField>
        )}
        {showMine && !readOnly && (
          <label className="mb-1 inline-flex items-center gap-2 text-sm font-semibold">
            <input type="checkbox" className="h-4 w-4" checked={mine} onChange={(e) => setMine(e.target.checked)} /> Only mine
          </label>
        )}
      </FilterBar>
      <CollectionView
        storageKey={storageKey}
        defaultView="grid"
        caption="Quizzes"
        columns={columns}
        items={list.items}
        getKey={(v) => v.id}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No quizzes found"
        emptyText={readOnly ? "No quizzes match these filters." : "Create your first quiz, or change the filters."}
        emptyAction={!readOnly ? emptyAction : undefined}
        renderCard={(v) => (
          <QuizCard
            quiz={cardQuiz(v)}
            to={openTo(v)}
            badges={<><StatusBadge status={v.status} />{showOwner && <Badge>{v.ownerName}</Badge>}</>}
            note={<span className="text-qm-muted-text">{VISIBILITY_LABEL[v.visibility] || v.visibility} - {windowText(v)}</span>}
            actions={readOnly ? undefined : itemsFor(v)}
            primary={readOnly ? <span className="text-sm text-qm-muted-text">{v.ownerName}</span> : <Button size="sm" to={`/manage/quizzes/${v.id}`}>{v.editable ? "Open builder" : "View"}</Button>}
          />
        )}
      />
      {dialogs}
    </div>
  );
};
export default StaffQuizList;
