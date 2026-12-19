import { get, post, put } from "./apiClient";

const q = "/api/org/quizzes";

/** Staff side of attempts: list and live monitor of a quiz, one attempt for marking, publishing. The server limits what each role sees. */
const attemptServices = {
  list: (quizId, params) => get(`${q}/${quizId}/attempts`, params),
  live: (quizId, params) => get(`${q}/${quizId}/attempts/live`, params),
  detail: (id) => get(`/api/org/attempts/${id}`),
  evaluate: (id, questionId, body) => put(`/api/org/attempts/${id}/answers/${questionId}/evaluation`, body),
  /** attemptIds omitted = every evaluated attempt you may see. */
  publish: (quizId, attemptIds) => post(`${q}/${quizId}/results/publish`, attemptIds && attemptIds.length ? { attemptIds } : {}),
};
export default attemptServices;
