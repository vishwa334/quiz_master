import React, { useCallback, useEffect, useState } from "react";
import { Link, useParams } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import Badge from "../../components/ui/Badge";
import StatusBadge from "../../components/ui/StatusBadge";
import LoadingBlock from "../../components/ui/LoadingBlock";
import AttemptAnswerCard from "../../components/attempts/AttemptAnswerCard";
import IntegrityTimeline from "../../components/attempts/IntegrityTimeline";
import PublishResultsButton from "../../components/attempts/PublishResultsButton";
import attemptServices from "../../services/attemptServices";
import { SUBMIT_REASON_LABEL } from "../../lib/attemptRules";
import { fmtDateTime } from "../../lib/format";
import { apiMessage } from "../../lib/quizRules";
import { plural } from "../../lib/plural";
import usePageMeta from "../../lib/usePageMeta";

const num = (v) => (v === null || v === undefined ? "-" : String(Number(v)));
const Stat = ({ label, value }) => (
  <div className="rounded-qm border border-qm-border bg-qm-surface p-qm-3">
    <dt className="text-xs font-semibold uppercase tracking-wide text-qm-muted-text">{label}</dt>
    <dd className="mt-1 font-heading text-xl font-bold tabular-nums text-qm-text">{value}</dd>
  </div>
);

/**
 * One attempt for marking (/manage/attempts/:id): the score, every answer with the correct answer and automatic marks,
 * marks and a comment for written answers, and the integrity timeline. Staff only; the server limits it to attempts you may see.
 */
const AttemptDetailPage = () => {
  const { id } = useParams();
  const [detail, setDetail] = useState(null);
  const [error, setError] = useState(null);
  usePageMeta(detail ? `Attempt - ${detail.student.name || detail.student.username}` : "Attempt");

  const load = useCallback(async () => {
    setError(null);
    try {
      setDetail(await attemptServices.detail(id));
    } catch (e) {
      setError(apiMessage(e.api, "Could not load this attempt."));
    }
  }, [id]);
  useEffect(() => { load(); }, [load]);

  if (!detail) return <LoadingBlock loading={!error} error={error} onRetry={load} />;
  const d = detail;
  const canMark = d.status !== "IN_PROGRESS" && d.status !== "PUBLISHED";
  const back = `/manage/quizzes/${d.quizId}?tab=attempts`;
  const reload = () => load();

  return (
    <div>
      <PageHeader
        title={`${d.student.name || d.student.username}: ${d.quizTitle}`}
        subtitle={
          <span className="inline-flex flex-wrap items-center gap-2">
            <StatusBadge status={d.status} />
            <span>Attempt #{d.attemptNo}</span>
            {d.submitReason && <span>- {SUBMIT_REASON_LABEL[d.submitReason] || d.submitReason}</span>}
            {d.student.registrationNo && <span>- {d.student.registrationNo}</span>}
          </span>
        }
        actions={
          <>
            <Link to={back} className="inline-flex items-center px-3 py-2 text-sm font-semibold">Back to attempts</Link>
            {["EVALUATED", "PUBLISHED"].includes(d.status) && <Button variant="secondary" to={`/results/${d.id}`}>Result card</Button>}
            {d.status === "EVALUATED" && <PublishResultsButton quizId={d.quizId} attemptIds={[d.id]} label="Publish this result" onDone={reload} />}
          </>
        }
      />
      {d.status === "IN_PROGRESS" && <p role="status" className="mb-qm-4 rounded-qm bg-teal-50 p-qm-3 text-sm text-teal-900">This student is still taking the quiz. Marks appear after they submit.</p>}
      {d.pendingCount > 0 && d.status !== "PUBLISHED" && <p role="status" className="mb-qm-4 rounded-qm bg-amber-50 p-qm-3 text-sm font-semibold text-amber-900">{plural(d.pendingCount, "written answer")} still to mark. The result can be published once all are marked.</p>}
      {d.status === "PUBLISHED" && <p role="status" className="mb-qm-4 rounded-qm bg-green-50 p-qm-3 text-sm text-green-900">This result is published ({fmtDateTime(d.publishedAt)}) and can no longer be changed.</p>}

      <dl className="mb-qm-6 grid grid-cols-2 gap-qm-3 sm:grid-cols-4 lg:grid-cols-6" aria-label="Attempt summary">
        <Stat label="Score" value={`${num(d.score)} / ${num(d.maxScore)}`} />
        <Stat label="Result" value={d.passed === true ? "Pass" : d.passed === false ? "Fail" : "-"} />
        <Stat label="Correct" value={num(d.correctCount)} />
        <Stat label="Wrong" value={num(d.incorrectCount)} />
        <Stat label="Not answered" value={num(d.unattemptedCount)} />
        <Stat label="Time taken" value={d.timeTakenSeconds != null ? `${Math.max(1, Math.round(d.timeTakenSeconds / 60))} min` : "-"} />
      </dl>
      <p className="mb-qm-4 flex flex-wrap gap-x-qm-4 text-sm text-qm-muted-text">
        <span>Started {fmtDateTime(d.startedAt)}</span>
        <span>Submitted {fmtDateTime(d.submittedAt)}</span>
        {d.negativeMarking && <Badge tone="danger">Negative marking</Badge>}
        {d.integrityCount > 0 && <Badge tone="warning">{plural(d.integrityCount, "integrity warning")}</Badge>}
      </p>

      <div className="grid gap-qm-6 xl:grid-cols-[minmax(0,1fr)_22rem]">
        <section aria-label="Answers" className="space-y-qm-4">
          {d.answers.map((a) => <AttemptAnswerCard key={a.questionId} attemptId={d.id} answer={a} canMark={canMark} onSaved={setDetail} />)}
        </section>
        <div className="xl:sticky xl:top-qm-4 xl:self-start">
          <IntegrityTimeline summary={d.eventSummary} events={d.events} total={d.eventCount} />
        </div>
      </div>
    </div>
  );
};
export default AttemptDetailPage;
