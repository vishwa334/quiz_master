import { fmtDateTime } from "../../lib/format";
import React, { useEffect, useState } from "react";
import { useDispatch } from "react-redux";
import { useNavigate } from "react-router-dom";
import { fetchQuizResult } from "../../actions/quizResultActions";
import * as quizResultConstants from "../../constants/quizResultConstants";
import PageHeader from "../../components/ui/PageHeader";
import CollectionView from "../../components/ui/CollectionView";
import { quizFigures } from "../../components/ui/QuizCard";
import usePageMeta from "../../lib/usePageMeta";

const AdminQuizResultPage = () => {
  usePageMeta("All results");
  const dispatch = useDispatch();
  const navigate = useNavigate();

  const [quizResults, setQuizResults] = useState(null);
  const token = JSON.parse(localStorage.getItem("jwtToken"));

  useEffect(() => {
    if (quizResults == null)
      fetchQuizResult(dispatch, null, token).then((data) => {
        if (data.type === quizResultConstants.FETCH_QUIZ_RESULT_SUCCESS) {
          setQuizResults(data.payload);
        } else {
          setQuizResults([]);
        }
      });
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!localStorage.getItem("jwtToken")) navigate("/");
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const columns = [
    { key: "quiz", header: "Quiz", render: (r) => <span className="font-semibold">{r.quiz.title}</span> },
    { key: "quizId", header: "Quiz Id", render: (r) => r.quiz.quizId },
    { key: "category", header: "Category", render: (r) => (r.quiz.category ? r.quiz.category.title : "-") },
    { key: "obtained", header: "Obtained marks", render: (r) => r.totalObtainedMarks },
    { key: "total", header: "Total marks", render: (r) => quizFigures(r.quiz).marks },
    { key: "date", header: "Date", render: (r) => fmtDateTime(r.attemptDatetime) },
  ];

  return (
    <div>
      <PageHeader title="All results" subtitle="Every quiz attempt, newest data first as the server sends it." />
      <CollectionView
        storageKey="admin-results"
        caption="All results"
        columns={columns}
        items={quizResults || []}
        getKey={(r) => r.quizResId ?? `${r.quiz.quizId}-${r.attemptDatetime}`}
        loading={quizResults === null}
        emptyTitle="No results to display"
        emptyText="Results appear here once people attempt quizzes."
      />
    </div>
  );
};

export default AdminQuizResultPage;
