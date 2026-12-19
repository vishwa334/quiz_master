import { fmtDateTime } from "./format";
import { resumeLink } from "./resumeLink";

export const quizPath = (slug) => `/quiz/${slug}`;
export const quizUrl = (slug) => `${window.location.origin}/quiz/${slug}`;

export const priceText = (q) => {
  if (!q || q.free || !q.pricePaise) return "Free";
  const rupees = q.pricePaise / 100;
  const sym = !q.currency || q.currency === "INR" ? "\u20B9" : `${q.currency} `;
  return `${sym}${Number.isInteger(rupees) ? rupees : rupees.toFixed(2)}`;
};

export const DIFFICULTY_LABEL = { EASY: "Easy", MEDIUM: "Medium", HARD: "Hard" };

/** Adapter: a public quiz card/detail -> the shape QuizCard and the learner lists already use. */
export const toCardQuiz = (q) => ({
  quizId: q.id,
  title: q.title,
  description: q.summary || q.description,
  category: q.categoryTitle ? { catId: q.categoryId, title: q.categoryTitle } : null,
  numOfQuestions: q.questionCount,
  durationMinutes: q.durationMinutes,
  maxMarks: q.totalMarks,
});

/**
 * The landing page's Start button. Returns {kind, label, to?, disabled, note?}.
 * kinds: LOGIN, START, RESUME, PAYMENT, UPCOMING, CLOSED, ATTEMPTS, ENGINE, CHECKING.
 * Logged out: the quiz's own facts decide (paid, engine, window), otherwise "Log in to start".
 * Logged in: the server's status (/api/me/quizzes/{slug}/status) decides; while it loads the button waits.
 */
export const startState = (quiz, status, loggedIn, statusFailed = false) => {
  const w = quiz.window || {};
  const fromQuiz = () => {
    if (!quiz.free) return { kind: "PAYMENT", label: "Payment opens soon", disabled: true };
    // every question type now runs in the exam engine (Phase 8), so requiresExamEngine no longer blocks anyone
    if (w.state === "UPCOMING") return { kind: "UPCOMING", label: `Opens on ${fmtDateTime(w.startsAt)}`, disabled: true };
    if (w.state === "CLOSED") return { kind: "CLOSED", label: `Closed on ${fmtDateTime(w.endsAt)}`, disabled: true };
    return null;
  };
  if (!loggedIn) {
    return fromQuiz() || { kind: "LOGIN", label: "Log in to start", to: `/login?returnTo=${encodeURIComponent(quizPath(quiz.slug))}`, disabled: false };
  }
  if (!status && !statusFailed) return { kind: "CHECKING", label: "Checking...", disabled: true };
  if (status && status.inProgressAttemptId) return { kind: "RESUME", label: "Resume", to: resumeLink(quiz.id, quiz.title, status.inProgressAttemptId), disabled: false };
  if (!status) return fromQuiz() || { kind: "START", label: "Start quiz", to: startLink(quiz), disabled: false };
  if (status.canStart) return { kind: "START", label: "Start quiz", to: startLink(quiz), disabled: false };
  switch (status.blockedReason) {
    case "ATTEMPTS": return { kind: "ATTEMPTS", label: "Attempts used up", disabled: true };
    case "PAYMENT_REQUIRED": return { kind: "PAYMENT", label: "Payment opens soon", disabled: true };
    case "REQUIRES_EXAM_ENGINE": return { kind: "ENGINE", label: "Opens with the new exam engine", disabled: true };
    case "WINDOW":
      return status.windowState === "CLOSED" || w.state === "CLOSED"
        ? { kind: "CLOSED", label: `Closed on ${fmtDateTime(w.endsAt)}`, disabled: true }
        : { kind: "UPCOMING", label: `Opens on ${fmtDateTime(w.startsAt)}`, disabled: true };
    default: return { kind: "CLOSED", label: "Not available right now", disabled: true };
  }
};

export const startLink = (quiz) => `/quizManual?quizId=${quiz.id}&minutes=${quiz.durationMinutes || 0}`;
