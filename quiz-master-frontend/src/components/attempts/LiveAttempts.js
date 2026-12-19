import React, { useEffect, useRef, useState } from "react";
import Badge from "../ui/Badge";
import Button from "../ui/Button";
import CollectionView from "../ui/CollectionView";
import StudentCell from "./StudentCell";
import { formatClock } from "../exam/ExamTimer";
import attemptServices from "../../services/attemptServices";
import useCursorList from "../../lib/useCursorList";
import { fmtDateTime } from "../../lib/format";

export const LIVE_REFRESH_MS = 15000;

/** Who is taking the quiz right now (IN_PROGRESS): progress, time left, last activity, warnings. Refreshes itself every 15 seconds. */
const LiveAttempts = ({ quizId, refreshMs = LIVE_REFRESH_MS }) => {
  const list = useCursorList((p) => attemptServices.live(quizId, p), {}, { limit: 50 });
  const [updated, setUpdated] = useState(null);
  const reload = useRef(list.reload);
  reload.current = list.reload;

  useEffect(() => {
    const id = setInterval(() => { reload.current(); }, refreshMs);
    return () => clearInterval(id);
  }, [refreshMs]);
  useEffect(() => { if (!list.loading) setUpdated(new Date()); }, [list.loading, list.items]);

  const columns = [
    { key: "student", header: "Student", render: (a) => <StudentCell student={a.student} /> },
    { key: "progress", header: "Answered", render: (a) => `${a.answeredCount} of ${a.questionCount}` },
    { key: "left", header: "Time left", render: (a) => <span className="tabular-nums">{formatClock(a.secondsLeft)}</span> },
    { key: "last", header: "Last activity", render: (a) => (a.lastActivityAt ? fmtDateTime(a.lastActivityAt) : "-") },
    { key: "started", header: "Started", render: (a) => fmtDateTime(a.startedAt) },
    { key: "integrity", header: "Warnings", render: (a) => (a.integrityCount > 0 ? <Badge tone="warning">{a.integrityCount}</Badge> : <span className="text-qm-muted-text">0</span>) },
  ];
  return (
    <CollectionView
      storageKey="quiz-live"
      defaultView="table"
      caption="Students taking this quiz now"
      columns={columns}
      items={list.items}
      getKey={(a) => a.id}
      loading={list.loading}
      error={list.error}
      hasMore={list.hasMore}
      onLoadMore={list.loadMore}
      emptyTitle="Nobody is taking this quiz right now"
      emptyText="Students appear here while their exam is running."
      toolbar={
        <div className="flex flex-wrap items-center gap-qm-3 text-sm text-qm-muted-text">
          <span role="status">{updated ? `Updated ${updated.toTimeString().slice(0, 8)}, refreshes every 15 seconds` : "Loading..."}</span>
          <Button size="sm" variant="secondary" onClick={list.reload}>Refresh now</Button>
        </div>
      }
    />
  );
};
export default LiveAttempts;
