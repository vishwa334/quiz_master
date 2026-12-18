import { fmtDateTime } from "../../lib/format";
import React, { useEffect, useState } from "react";
import { useDispatch } from "react-redux";
import { useNavigate } from "react-router-dom";
import { fetchQuizResult } from "../../actions/quizResultActions";
import * as quizResultConstants from "../../constants/quizResultConstants";
import PageHeader from "../../components/ui/PageHeader";
import Button from "../../components/ui/Button";
import CollectionView from "../../components/ui/CollectionView";
import { quizFigures } from "../../components/ui/QuizCard";
import usePageMeta from "../../lib/usePageMeta";

const UserQuizResultPage = () => {
  usePageMeta("My results");
  const dispatch = useDispatch();
  const navigate = useNavigate();

  const [quizResults, setQuizResults] = useState(null);
  const token = JSON.parse(localStorage.getItem("jwtToken"));
  const user = JSON.parse(localStorage.getItem("user"));
  const userId = user ? user.userId : null;

  useEffect(() => {
    if (quizResults == null)
      fetchQuizResult(dispatch, userId, token).then((data) => {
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
      <PageHeader title="My results" subtitle="Your quiz attempts." />
      <CollectionView
        storageKey="student-results"
        defaultView="grid"
        caption="My results"
        columns={columns}
        items={quizResults || []}
        getKey={(r) => r.quizResId ?? `${r.quiz.quizId}-${r.attemptDatetime}`}
        loading={quizResults === null}
        emptyTitle="No results to display"
        emptyText="Attempt any quiz and your result will show up here."
        emptyAction={<Button to="/quizzes">Browse quizzes</Button>}
      />
    </div>
  );
};

export default UserQuizResultPage;
