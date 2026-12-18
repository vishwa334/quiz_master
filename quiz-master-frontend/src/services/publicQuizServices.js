import axios from "axios";
import { get, put, readApi } from "./apiClient";

/** Public calls are sent without the login token on purpose: anyone may open them and a stale token must not break them. */
const open = async (url, params) => {
  try {
    const clean = {};
    Object.entries(params || {}).forEach(([k, v]) => {
      if (v !== undefined && v !== null && v !== "") clean[k] = v;
    });
    return (await axios.get(url, { params: clean })).data;
  } catch (error) {
    error.api = readApi(error);
    throw error;
  }
};

/** Public quizzes (landing page, explore, home rows), the signed-in person's status, the owner's public link and the admin's featured list. */
const publicQuizServices = {
  getQuiz: (slug) => open(`/api/public/quizzes/${encodeURIComponent(slug)}`),
  /** cursor is an opaque string: pass nextCursor back unchanged. */
  listQuizzes: (params) => open("/api/public/quizzes", params),
  home: () => open("/api/public/home/quizzes"),
  myStatus: (slug) => get(`/api/me/quizzes/${encodeURIComponent(slug)}/status`),
  slugAvailable: (slug, quizId) => get("/api/org/quizzes/public-slug-available", { slug, quizId }),
  changeSlug: (id, slug) => put(`/api/org/quizzes/${id}/public-slug`, { slug }),
  featured: () => get("/api/admin/featured-quizzes"),
  featuredCandidates: (params) => get("/api/admin/featured-quizzes/candidates", params),
  saveFeatured: (quizIds) => put("/api/admin/featured-quizzes", { quizIds }),
};
export default publicQuizServices;
