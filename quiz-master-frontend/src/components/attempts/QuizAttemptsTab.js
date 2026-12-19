import React, { useState } from "react";
import Badge from "../ui/Badge";
import Button from "../ui/Button";
import CollectionView from "../ui/CollectionView";
import FilterBar from "../ui/FilterBar";
import FormField from "../ui/FormField";
import StatusBadge from "../ui/StatusBadge";
import Tabs, { TabPanel } from "../ui/Tabs";
import ActionMenu from "../ui/ActionMenu";
import LiveAttempts from "./LiveAttempts";
import PublishResultsButton from "./PublishResultsButton";
import StudentCell from "./StudentCell";
import attemptServices from "../../services/attemptServices";
import useCursorList from "../../lib/useCursorList";
import useDebounced from "../../lib/useDebounced";
import { ATTEMPT_STATUS_OPTIONS } from "../../lib/attemptRules";
import { fmtDateTime } from "../../lib/format";
import { useNavigate } from "react-router-dom";

const STATUS_TEXT = { IN_PROGRESS: "In progress", SUBMITTED: "Submitted", EVALUATED: "Evaluated", PUBLISHED: "Published" };
const num = (v) => (v === null || v === undefined ? "-" : String(Number(v)));

export const ScoreCell = ({ a }) => (
  <span className="tabular-nums">
    <span className="font-semibold">{num(a.score)} / {num(a.maxScore)}</span>
    {a.pendingCount > 0 && <span className="block text-xs font-semibold text-amber-800">{a.pendingCount} to mark</span>}
    {a.passed === true && <Badge tone="success" className="ml-1">Pass</Badge>}
    {a.passed === false && <Badge tone="danger" className="ml-1">Fail</Badge>}
  </span>
);

/**
 * Quiz builder, Attempts tab. "All attempts" (filters, select evaluated ones, publish) and "Live" (who is taking it now).
 * The server decides which attempts this person may see (college admin all, teacher their students, creator their own quizzes).
 */
const QuizAttemptsTab = ({ quizId }) => {
  const navigate = useNavigate();
  const [sub, setSub] = useState("list");
  const [status, setStatus] = useState("");
  const [search, setSearch] = useState("");
  const q = useDebounced(search, 300);
  const list = useCursorList((p) => attemptServices.list(quizId, p), { status, q }, { limit: 20, enabled: sub === "list" });
  const [picked, setPicked] = useState(() => new Set());

  const toggle = (id) => setPicked((old) => {
    const next = new Set(old);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    return next;
  });
  const open = (a) => navigate(`/manage/attempts/${a.id}`);

  const columns = [
    {
      key: "select", header: "Select",
      render: (a) => (
        <input
          type="checkbox"
          className="h-5 w-5"
          aria-label={`Select ${a.student.name || a.student.username}`}
          checked={picked.has(a.id)}
          disabled={a.status !== "EVALUATED"}
          title={a.status === "EVALUATED" ? undefined : "Only evaluated results can be published"}
          onChange={() => toggle(a.id)}
        />
      ),
    },
    { key: "student", header: "Student", render: (a) => <StudentCell student={a.student} /> },
    { key: "attemptNo", header: "Attempt", render: (a) => `#${a.attemptNo}` },
    { key: "started", header: "Started", render: (a) => fmtDateTime(a.startedAt) },
    { key: "submitted", header: "Submitted", render: (a) => fmtDateTime(a.submittedAt) },
    { key: "score", header: "Score", render: (a) => <ScoreCell a={a} /> },
    { key: "status", header: "Status", render: (a) => <StatusBadge status={a.status} /> },
    { key: "integrity", header: "Integrity", render: (a) => (a.integrityCount > 0 ? <Badge tone="warning">{a.integrityCount} {a.integrityCount === 1 ? "warning" : "warnings"}</Badge> : <span className="text-qm-muted-text">Clean</span>) },
    { key: "actions", header: "Actions", render: (a) => <ActionMenu label={`Actions for ${a.student.name || a.student.username}`} actions={[{ key: "open", label: a.pendingCount > 0 ? "Open and mark" : "Open", onClick: () => open(a) }]} /> },
  ];

  return (
    <div>
      <Tabs
        tabs={[{ id: "att-list", label: "All attempts" }, { id: "att-live", label: "Live now" }]}
        value={sub === "list" ? "att-list" : "att-live"}
        onChange={(id) => setSub(id === "att-list" ? "list" : "live")}
        label="Attempt views"
      />
      {sub === "live" ? (
        <TabPanel id="att-live"><LiveAttempts quizId={quizId} /></TabPanel>
      ) : (
        <TabPanel id="att-list">
          <FilterBar label="Attempt filters">
            <FormField className="!mb-0" label="Search student" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Name or username" />
            <FormField className="!mb-0" as="select" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="">All</option>
              {ATTEMPT_STATUS_OPTIONS.map((s) => <option key={s} value={s}>{STATUS_TEXT[s]}</option>)}
            </FormField>
            <div className="flex flex-wrap gap-qm-2">
              <PublishResultsButton quizId={quizId} attemptIds={[...picked]} label={`Publish selected (${picked.size})`} disabled={picked.size === 0} variant="secondary" onDone={() => { setPicked(new Set()); list.reload(); }} />
              <PublishResultsButton quizId={quizId} onDone={() => { setPicked(new Set()); list.reload(); }} />
            </div>
          </FilterBar>
          <CollectionView
            storageKey="quiz-attempts"
            defaultView="table"
            caption="Attempts at this quiz"
            columns={columns}
            items={list.items}
            getKey={(a) => a.id}
            loading={list.loading}
            error={list.error}
            hasMore={list.hasMore}
            onLoadMore={list.loadMore}
            emptyTitle="No attempts yet"
            emptyText="When students take this quiz, their attempts appear here."
            emptyAction={status || q ? <Button variant="secondary" onClick={() => { setStatus(""); setSearch(""); }}>Clear filters</Button> : null}
          />
        </TabPanel>
      )}
    </div>
  );
};
export default QuizAttemptsTab;
