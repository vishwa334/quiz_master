/** Link to the exam window that resumes a running attempt (the server returns the running attempt for the quiz). */
export const resumeLink = (quizId, title, attemptId) =>
  `/questions/?quizId=${encodeURIComponent(quizId)}&quizTitle=${encodeURIComponent(title || "Quiz")}${attemptId ? `&attemptId=${encodeURIComponent(attemptId)}` : ""}`;
