import React from "react";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import CollectionView from "../../components/ui/CollectionView";
import ResultState from "../../components/exam/ResultState";
import examServices from "../../services/examServices";
import useCursorList from "../../lib/useCursorList";
import { fmtDateTime } from "../../lib/format";
import { resumeLink } from "../../lib/resumeLink";
import usePageMeta from "../../lib/usePageMeta";
import { useNavigate } from "react-router-dom";
import { isLoggedIn } from "../../lib/session";

/** A running attempt can be resumed until its deadline passes (then the server closes it). */
const resumable = (a) => a.status === "IN_PROGRESS" && (!a.deadlineAt || new Date(a.deadlineAt).getTime() > Date.now());

/** My results (/quizResults): every attempt with its state: In progress, Awaiting evaluation, Results held, or the score with Pass / Fail once published. */
const UserQuizResultPage = () => {
  usePageMeta("My results");
  const navigate = useNavigate();
  const list = useCursorList(examServices.myAttempts, {}, { limit: 20 });

  React.useEffect(() => {
    if (!isLoggedIn()) navigate("/");
  }, [navigate]);

  const columns = [
    { key: "quiz", header: "Quiz", render: (a) => <span className="font-semibold">{a.quizTitle}</span> },
    { key: "attempt", header: "Attempt", render: (a) => `#${a.attemptNo}` },
    { key: "result", header: "Result", render: (a) => <ResultState attempt={a} /> },
    { key: "started", header: "Started", render: (a) => fmtDateTime(a.startedAt) },
    { key: "submitted", header: "Submitted", render: (a) => fmtDateTime(a.submittedAt) },
    { key: "actions", header: "Actions", render: (a) => (resumable(a) ? <Button size="sm" to={resumeLink(a.quizId, a.quizTitle, a.id)} aria-label={`Resume ${a.quizTitle}`}>Resume</Button> : <span className="text-qm-muted-text">-</span>) },
  ];

  return (
    <div>
      <PageHeader title="My results" subtitle="Your quiz attempts." />
      <CollectionView
        storageKey="student-results"
        defaultView="grid"
        caption="My results"
        columns={columns}
        items={list.items}
        getKey={(a) => a.id}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No results to display"
        emptyText="Attempt any quiz and your result will show up here."
        emptyAction={<Button to="/quizzes">Browse quizzes</Button>}
      />
    </div>
  );
};

export default UserQuizResultPage;
