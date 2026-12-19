import { get, post, put } from "./apiClient";
import { getToken } from "../lib/session";

/** The exam window's calls: the old quiz page data, plus the attempt API (start/resume, autosave, events, submit, my attempts). */
const examServices = {
  /** The quiz itself in the old shape (title, description, instructions, figures, window, your attempts). */
  quiz: (quizId) => get(`/api/quiz/${encodeURIComponent(quizId)}`),
  questions: (quizId) => get("/api/question/", { quizId }),
  submit: (quizId, answers) => post(`/api/quizResult/submit?quizId=${encodeURIComponent(quizId)}`, answers),

  /** Starts an attempt, or returns the running one (resume). */
  startAttempt: (quizId) => post("/api/attempts", { quizId }),
  getAttempt: (id) => get(`/api/attempts/${id}`),
  /** payload: {selectedOptionIds, textAnswer, markedForReview, visited}. Idempotent. */
  saveAnswer: (id, questionId, payload) => put(`/api/attempts/${id}/answers/${questionId}`, payload),
  /** answers: [{questionId, selectedOptionIds, textAnswer, markedForReview, visited}] (up to 200): the offline catch-up. */
  saveAnswers: (id, answers) => put(`/api/attempts/${id}/answers`, { answers }),
  /** events: [{type, details}] (up to 50). */
  sendEvents: (id, events) => post(`/api/attempts/${id}/events`, { events }),
  submitAttempt: (id) => post(`/api/attempts/${id}/submit`),
  myAttempts: (params) => get("/api/me/attempts", params),

  /**
   * Last-chance event report while the page is closing. A browser beacon cannot carry the bearer token, so this is a
   * keep-alive request (same effect: it still completes after the page is gone).
   */
  leaveBeacon: (id, events) => {
    try {
      const token = getToken();
      if (typeof fetch !== "function") return false;
      fetch(`/api/attempts/${id}/events`, {
        method: "POST",
        keepalive: true,
        headers: { "Content-Type": "application/json", ...(token ? { Authorization: `Bearer ${token}` } : {}) },
        body: JSON.stringify({ events }),
      }).catch(() => {});
      return true;
    } catch (e) {
      return false;
    }
  },
};
export default examServices;
