import React, { useCallback, useEffect, useMemo, useState } from "react";
import { Link, useLocation, useNavigate } from "react-router-dom";
import { toast } from "react-toastify";
import ExamWindow from "../../components/exam/ExamWindow";
import { toExamQuestion } from "../../components/exam/legacyQuestion";
import LoadingBlock from "../../components/ui/LoadingBlock";
import examServices from "../../services/examServices";
import usePageMeta from "../../lib/usePageMeta";

// Old business rule when the quiz has no duration of its own: 2 minutes per question.
const SECONDS_PER_QUESTION = 2 * 60;

const REASON = {
  REQUIRES_EXAM_ENGINE: "This quiz opens with the new exam engine.",
  EXAM_NOT_OPEN: "This exam has not opened yet.",
  EXAM_CLOSED: "This exam is closed.",
  ATTEMPTS_EXHAUSTED: "You have used all your attempts for this quiz.",
};

/** The exam window route (/questions/?quizId=..&quizTitle=..&minutes=..): loads the questions, then shows the new quiz window. */
const UserQuestionsPage = () => {
  const navigate = useNavigate();
  const { search } = useLocation();
  const params = useMemo(() => new URLSearchParams(search), [search]);
  const quizId = params.get("quizId");
  const quizTitle = params.get("quizTitle") || "Quiz";
  const minutes = Number(params.get("minutes")) || 0;
  usePageMeta(quizTitle);
  const [questions, setQuestions] = useState(null);
  const [error, setError] = useState(null);

  useEffect(() => {
    let live = true;
    examServices
      .questions(quizId)
      .then((list) => live && setQuestions((Array.isArray(list) ? list : []).map(toExamQuestion)))
      .catch((e) => live && setError(REASON[e.api && e.api.code] || (e.api && e.api.message) || "Could not load the quiz."));
    return () => { live = false; };
  }, [quizId]);

  const onSubmit = useCallback(async (sheet) => {
    const result = await examServices.submit(quizId, sheet);
    toast.success(`You scored ${result.totalObtainedMarks} marks in ${quizTitle}.`, { position: "top-center" });
    setTimeout(() => navigate("/quizResults"), 1200);
    return result;
  }, [quizId, quizTitle, navigate]);

  if (error) {
    return (
      <div className="mx-auto max-w-lg p-qm-6 text-center">
        <p role="alert" className="font-semibold text-qm-danger">{error}</p>
        <p className="mt-qm-4"><Link to="/my-exams">Back to my exams</Link></p>
      </div>
    );
  }
  if (questions === null) return <LoadingBlock loading />;
  if (questions.length === 0) {
    return (
      <div className="mx-auto max-w-lg p-qm-6 text-center">
        <p>This quiz has no questions yet.</p>
        <p className="mt-qm-4"><Link to="/my-exams">Back to my exams</Link></p>
      </div>
    );
  }
  const seconds = (minutes > 0 ? minutes : questions.length * 2) * 60;
  return <ExamWindow title={quizTitle} questions={questions} durationSeconds={seconds || questions.length * SECONDS_PER_QUESTION} onSubmit={onSubmit} />;
};

export default UserQuestionsPage;
