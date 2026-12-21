import axios from "axios";
import { del, get, getBlob, post, put, putFile, readApi } from "./apiClient";

const org = "/api/org";

/** Results, result cards, review, certificates, grade scales, photo/logo and public verification (PHASE9_SPEC section 2). */
const resultServices = {
  // profile photo and college logo
  setPhoto: (file) => putFile("/api/me/photo", file),
  removePhoto: () => del("/api/me/photo"),
  setLogo: (file) => putFile(`${org}/logo`, file),
  removeLogo: () => del(`${org}/logo`),
  // result card and review
  card: (attemptId) => get(`/api/attempts/${attemptId}/result-card`),
  cardPdf: (attemptId) => getBlob(`/api/attempts/${attemptId}/result-card.pdf`),
  review: (attemptId) => get(`/api/attempts/${attemptId}/review`),
  // certificates (student)
  myCertificates: (params) => get("/api/me/certificates", params),
  certificatePdf: (id) => getBlob(`/api/certificates/${id}.pdf`),
  // certificates (staff)
  issueCertificate: (attemptId) => post(`${org}/attempts/${attemptId}/certificate`),
  issueCertificates: (quizId, attemptIds) => post(`${org}/quizzes/${quizId}/certificates`, { attemptIds }),
  revokeCertificate: (id, reason) => post(`${org}/certificates/${id}/revoke`, { reason }),
  // staff statistics
  summary: (quizId) => get(`${org}/quizzes/${quizId}/results/summary`),
  resultsCsv: (quizId) => getBlob(`${org}/quizzes/${quizId}/results.csv`),
  studentResults: (userId, params) => get(`${org}/students/${userId}/results`, params),
  // grade scales
  getGradeScale: () => get(`${org}/grade-scale`),
  saveGradeScale: (bands) => put(`${org}/grade-scale`, { bands }),
  resetGradeScale: () => del(`${org}/grade-scale`),
  getDefaultGradeScale: () => get("/api/admin/grade-scale/default"),
  saveDefaultGradeScale: (bands) => put("/api/admin/grade-scale/default", { bands }),
  // public check (no token, no login redirect)
  verify: async (code) => {
    try {
      return (await axios.get(`/api/public/verify/${encodeURIComponent(code)}`)).data;
    } catch (e) {
      e.api = readApi(e);
      throw e;
    }
  },
};
export default resultServices;
