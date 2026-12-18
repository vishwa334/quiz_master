import { get, post } from "./apiClient";

/** The exam window's calls: the quiz's questions (old shape, no answers) and the answer sheet submit. */
const examServices = {
  questions: (quizId) => get("/api/question/", { quizId }),
  submit: (quizId, answers) => post(`/api/quizResult/submit?quizId=${encodeURIComponent(quizId)}`, answers),
};
export default examServices;
