import React, { useMemo } from "react";
import { useLocation } from "react-router-dom";
import AttemptExam from "../../components/exam/AttemptExam";
import usePageMeta from "../../lib/usePageMeta";

/**
 * The exam window route (/questions/?quizId=..&quizTitle=..[&attemptId=..]): the exam engine's attempt. It starts the attempt,
 * or resumes the running one, after the student enters full screen.
 */
const UserQuestionsPage = () => {
  const { search } = useLocation();
  const params = useMemo(() => new URLSearchParams(search), [search]);
  const quizId = params.get("quizId");
  const attemptId = params.get("attemptId");
  const quizTitle = params.get("quizTitle") || "Quiz";
  usePageMeta(quizTitle);
  return <AttemptExam key={`${quizId}-${attemptId}`} quizId={quizId} attemptId={attemptId} quizTitle={quizTitle} />;
};

export default UserQuestionsPage;
