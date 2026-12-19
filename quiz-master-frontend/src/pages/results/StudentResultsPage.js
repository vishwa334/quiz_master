import React from "react";
import { Link, useParams } from "react-router-dom";
import PageHeader from "../../components/ui/PageHeader";
import Badge from "../../components/ui/Badge";
import StatusBadge from "../../components/ui/StatusBadge";
import CollectionView from "../../components/ui/CollectionView";
import ActionMenu from "../../components/ui/ActionMenu";
import resultServices from "../../services/resultServices";
import useCursorList from "../../lib/useCursorList";
import { downloadWithToast, marks, pct } from "../../lib/resultRules";
import { fmtDateTime } from "../../lib/format";
import { useNavigate } from "react-router-dom";
import usePageMeta from "../../lib/usePageMeta";

/** A student's results for staff (/manage/students/:userId/results): evaluated and published attempts within the staff member's scope. */
const StudentResultsPage = () => {
  usePageMeta("Student results");
  const { userId } = useParams();
  const navigate = useNavigate();
  const list = useCursorList((p) => resultServices.studentResults(userId, p), {}, { limit: 20 });
  const columns = [
    { key: "quiz", header: "Quiz", render: (r) => <span className="font-semibold">{r.quizTitle}</span> },
    { key: "attempt", header: "Attempt", render: (r) => `#${r.attemptNo}` },
    { key: "score", header: "Score", render: (r) => <span className="tabular-nums">{marks(r.score)} / {marks(r.maxScore)}</span> },
    { key: "pct", header: "Percentage / grade", render: (r) => `${pct(r.percentage)}${r.grade ? ` / ${r.grade}` : ""}` },
    { key: "result", header: "Result", render: (r) => (r.passed === true ? <Badge tone="success">Pass</Badge> : r.passed === false ? <Badge tone="danger">Fail</Badge> : "-") },
    { key: "status", header: "Status", render: (r) => <StatusBadge status={r.status} /> },
    { key: "submitted", header: "Submitted", render: (r) => fmtDateTime(r.submittedAt) },
    { key: "cert", header: "Certificate", render: (r) => (r.certificateId ? <StatusBadge status="ISSUED" /> : "-") },
    {
      key: "actions", header: "Actions",
      render: (r) => (
        <ActionMenu
          label={`Actions for ${r.quizTitle} attempt ${r.attemptNo}`}
          actions={[
            { key: "card", label: "Result card", onClick: () => navigate(`/results/${r.attemptId}`) },
            { key: "pdf", label: "Download PDF", onClick: () => downloadWithToast(() => resultServices.cardPdf(r.attemptId), `result-card-${r.attemptId}.pdf`, "Could not download the PDF.") },
            { key: "attempt", label: "Open attempt", onClick: () => navigate(`/manage/attempts/${r.attemptId}`) },
          ]}
        />
      ),
    },
  ];
  return (
    <div>
      <PageHeader title="Student results" subtitle="Every evaluated or published attempt of this student that you may see." actions={<Link to="/manage/quizzes" className="inline-flex items-center px-3 py-2 text-sm font-semibold">Back to quizzes</Link>} />
      <CollectionView
        storageKey="student-results-staff"
        defaultView="table"
        caption="Student results"
        columns={columns}
        items={list.items}
        getKey={(r) => r.attemptId}
        loading={list.loading}
        error={list.error}
        hasMore={list.hasMore}
        onLoadMore={list.loadMore}
        emptyTitle="No results to show"
        emptyText="This student has no evaluated attempts you can see."
      />
    </div>
  );
};
export default StudentResultsPage;
