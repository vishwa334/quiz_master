/**
 * Why a learner cannot start a quiz right now, or null when they can (mirrors the server's checks: window, attempt
 * limit, no questions). `now` is a number of ms. The server still has the last word.
 */
export const startBlock = (quiz, now = Date.now()) => {
  if (!quiz) return null;
  if (!(Number(quiz.numOfQuestions) > 0)) return { code: "NO_QUESTIONS" };
  if (quiz.startsAt && new Date(quiz.startsAt).getTime() > now) return { code: "EXAM_NOT_OPEN", at: quiz.startsAt };
  if (quiz.endsAt && new Date(quiz.endsAt).getTime() < now) return { code: "EXAM_CLOSED", at: quiz.endsAt };
  if (quiz.maxAttempts != null && Number(quiz.attemptsUsed) >= Number(quiz.maxAttempts)) return { code: "ATTEMPTS_EXHAUSTED" };
  return null;
};
