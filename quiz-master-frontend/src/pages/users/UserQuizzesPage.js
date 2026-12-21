import React, { useEffect, useState } from "react";
import { useNavigate } from "react-router-dom";
import { useDispatch, useSelector } from "react-redux";
import { fetchQuizzes } from "../../actions/quizzesActions";
import PageHeader from "../../components/ui/PageHeader";
import QuizCollection from "../../components/quiz/QuizCollection";
import usePageMeta from "../../lib/usePageMeta";

const UserQuizzesPage = () => {
  usePageMeta("Quizzes");
  const navigate = useNavigate();
  const dispatch = useDispatch();
  const urlParams = new URLSearchParams(window.location.search);
  const catId = urlParams.get("catId");
  const token = JSON.parse(localStorage.getItem("jwtToken"));

  const quizzesReducer = useSelector((state) => state.quizzesReducer);
  const [quizzes, setQuizzes] = useState(quizzesReducer.quizzes);
  const [loading, setLoading] = useState(false);

  useEffect(() => {
    if (quizzes.length === 0) {
      setLoading(true);
      fetchQuizzes(dispatch, token).then((data) => {
        setQuizzes(data.payload);
        setLoading(false);
      });
    }
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  useEffect(() => {
    if (!localStorage.getItem("jwtToken")) navigate("/");
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  const shown = (quizzes || []).filter((q) => catId == null || (q.category && String(q.category.catId) === catId));
  return (
    <div>
      <PageHeader title="Quizzes" subtitle="Pick a quiz and start when you are ready." />
      <QuizCollection quizzes={shown} loading={loading || !quizzes} storageKey="student-quizzes" emptyText="No quizzes are available to you yet." />
    </div>
  );
};

export default UserQuizzesPage;
