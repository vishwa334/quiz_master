import { del, get, getBlob, post, put, upload } from "./apiClient";

const q = "/api/org/quizzes";
const qs = "/api/org/questions";

/** Staff quiz and question-bank APIs (organisation comes from the token), categories, assignments and the student's exam list. */
const quizManageServices = {
  // quizzes
  listQuizzes: (params) => get(q, params),
  getQuiz: (id) => get(`${q}/${id}`),
  createQuiz: (body) => post(q, body),
  updateQuiz: (id, body) => put(`${q}/${id}`, body),
  publish: (id) => post(`${q}/${id}/publish`),
  unpublish: (id) => post(`${q}/${id}/unpublish`),
  archive: (id) => post(`${q}/${id}/archive`),
  restore: (id) => post(`${q}/${id}/restore`),
  duplicate: (id) => post(`${q}/${id}/duplicate`),
  listQuizQuestions: (id) => get(`${q}/${id}/questions`),
  setQuizQuestions: (id, questions) => put(`${q}/${id}/questions`, { questions }),
  addNewQuestion: (id, body) => post(`${q}/${id}/questions/new`, body),
  adminListQuizzes: (params) => get("/api/admin/quizzes", params),
  // assignments
  listAssignments: (id, params) => get(`${q}/${id}/assignments`, params),
  assign: (id, body) => post(`${q}/${id}/assignments`, body),
  unassign: (id, assignmentId) => del(`${q}/${id}/assignments/${assignmentId}`),
  // question bank
  listQuestions: (params) => get(qs, params),
  getQuestion: (id) => get(`${qs}/${id}`),
  createQuestion: (body) => post(qs, body),
  updateQuestion: (id, body) => put(`${qs}/${id}`, body),
  archiveQuestion: (id) => post(`${qs}/${id}/archive`),
  duplicateQuestion: (id) => post(`${qs}/${id}/duplicate`),
  exportQuestions: (params) => getBlob(`${qs}/export.csv${params ? `?${new URLSearchParams(params).toString()}` : ""}`),
  importTemplate: () => getBlob(`${qs}/import/template`),
  uploadImport: (file) => upload(`${qs}/import`, file),
  getImport: (id) => get(`${qs}/import/${id}`),
  listImports: (params) => get(`${qs}/import`, params),
  listImportRows: (id, params) => get(`${qs}/import/${id}/rows`, params),
  importErrors: (id) => getBlob(`${qs}/import/${id}/errors.csv`),
  commitImport: (id) => post(`${qs}/import/${id}/commit`),
  cancelImport: (id) => post(`${qs}/import/${id}/cancel`),
  // categories
  categoryTree: () => get("/api/categories/tree"),
  adminCategoryTree: () => get("/api/admin/categories/tree"),
  createCategory: (body) => post("/api/admin/categories", body),
  updateCategory: (id, body) => put(`/api/admin/categories/${id}`, body),
  archiveCategory: (id) => post(`/api/admin/categories/${id}/archive`),
  restoreCategory: (id) => post(`/api/admin/categories/${id}/restore`),
  // student
  myExams: (params) => get("/api/me/exams", params),
};
export default quizManageServices;
