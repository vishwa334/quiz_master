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
import ResultSummary from "../results/ResultSummary";
import useCertificateActions from "../results/useCertificateActions";
import { canIssue, canRevoke, pct } from "../../lib/resultRules";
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
  const [summaryKey, setSummaryKey] = useState(0);
  const certs = useCertificateActions({
    quizId,
    nameOf: (a) => a.student.name || a.student.username,
    onDone: () => { list.reload(); setSummaryKey((k) => k + 1); },
  });
  const selectable = (a) => a.status === "EVALUATED" || canIssue(a);
  const chosen = list.items.filter((a) => picked.has(a.id));
  const toPublish = chosen.filter((a) => a.status === "EVALUATED");
  const toIssue = chosen.filter(canIssue);

  const toggle = (id) => setPicked((old) => {
    const next = new Set(old);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    return next;
  });
  const open = (a) => navigate(`/manage/attempts/${a.id}`);

  const who = (a) => a.student.name || a.student.username;
  const attemptActions = (a) => {
    const acts = [{ key: "open", label: a.pendingCount > 0 ? "Open and mark" : "Open", onClick: () => open(a) }];
    if (["EVALUATED", "PUBLISHED"].includes(a.status)) acts.push({ key: "card", label: "Result card", ariaLabel: `Result card of ${who(a)}`, onClick: () => navigate(`/results/${a.id}`) });
    if (canIssue(a)) acts.push({ key: "issue", label: "Issue certificate", ariaLabel: `Issue certificate to ${who(a)}`, onClick: () => certs.issueOne(a) });
    if (canRevoke(a)) acts.push({ key: "revoke", label: "Revoke certificate", danger: true, ariaLabel: `Revoke certificate of ${who(a)}`, onClick: () => certs.revoke(a) });
    if (a.student.userId) acts.push({ key: "student", label: "Student's results", ariaLabel: `Results of ${who(a)}`, onClick: () => navigate(`/manage/students/${a.student.userId}/results`) });
    return acts;
  };

  const columns = [
    {
      key: "select", header: "Select",
      render: (a) => (
        <input
          type="checkbox"
          className="h-5 w-5"
          aria-label={`Select ${a.student.name || a.student.username}`}
          checked={picked.has(a.id)}
          disabled={!selectable(a)}
          title={selectable(a) ? undefined : "Only evaluated results can be published, and only passed published results can get a certificate"}
          onChange={() => toggle(a.id)}
        />
      ),
    },
    { key: "student", header: "Student", render: (a) => <StudentCell student={a.student} /> },
    { key: "attemptNo", header: "Attempt", render: (a) => `#${a.attemptNo}` },
    { key: "started", header: "Started", render: (a) => fmtDateTime(a.startedAt) },
    { key: "submitted", header: "Submitted", render: (a) => fmtDateTime(a.submittedAt) },
    { key: "score", header: "Score", render: (a) => <ScoreCell a={a} /> },
    { key: "pct", header: "Percentage / grade", render: (a) => (a.percentage !== null && a.percentage !== undefined ? `${pct(a.percentage)}${a.grade ? ` / ${a.grade}` : ""}` : "-") },
    { key: "status", header: "Status", render: (a) => <StatusBadge status={a.status} /> },
    { key: "cert", header: "Certificate", render: (a) => (a.certificateId ? <StatusBadge status="ISSUED" /> : <span className="text-qm-muted-text">-</span>) },
    { key: "integrity", header: "Integrity", render: (a) => (a.integrityCount > 0 ? <Badge tone="warning">{a.integrityCount} {a.integrityCount === 1 ? "warning" : "warnings"}</Badge> : <span className="text-qm-muted-text">Clean</span>) },
    { key: "actions", header: "Actions", render: (a) => <ActionMenu label={`Actions for ${a.student.name || a.student.username}`} actions={attemptActions(a)} /> },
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
          <ResultSummary quizId={quizId} refreshKey={summaryKey} />
          {certs.modals}
          <FilterBar label="Attempt filters">
            <FormField className="!mb-0" label="Search student" value={search} onChange={(e) => setSearch(e.target.value)} placeholder="Name or username" />
            <FormField className="!mb-0" as="select" label="Status" value={status} onChange={(e) => setStatus(e.target.value)}>
              <option value="">All</option>
              {ATTEMPT_STATUS_OPTIONS.map((s) => <option key={s} value={s}>{STATUS_TEXT[s]}</option>)}
            </FormField>
            <div className="flex flex-wrap gap-qm-2">
              <PublishResultsButton quizId={quizId} attemptIds={toPublish.map((a) => a.id)} label={`Publish selected (${toPublish.length})`} disabled={toPublish.length === 0} variant="secondary" onDone={() => { setPicked(new Set()); list.reload(); setSummaryKey((k) => k + 1); }} />
              <Button variant="secondary" disabled={toIssue.length === 0} onClick={() => certs.issueMany(toIssue)}>{`Issue certificates (${toIssue.length})`}</Button>
              <PublishResultsButton quizId={quizId} onDone={() => { setPicked(new Set()); list.reload(); setSummaryKey((k) => k + 1); }} />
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
