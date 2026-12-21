import axios from "axios";
import { get, post, put, readApi, upload } from "./apiClient";

/** Individual creators: sign-up, own profile and media, public page (no login) and the platform admin's list. */
const creatorServices = {
  slugSuggestion: (name) => get("/api/creators/slug-suggestion", { name }),
  slugAvailable: (slug) => get("/api/creators/slug-available", { slug }),
  becomeCreator: (body) => post("/api/me/creator", body),
  getProfile: () => get("/api/creator/profile"),
  updateProfile: (body) => put("/api/creator/profile", body),
  changeSlug: (slug) => put("/api/creator/slug", { slug }),
  listMedia: (params) => get("/api/creator/media", params),
  uploadMedia: (file) => upload("/api/creator/media", file),
  /** Public page: sent without the login token on purpose (anyone may open it, a stale token must not break it). */
  getPublic: async (slug) => {
    try {
      return (await axios.get(`/api/public/creators/${encodeURIComponent(slug)}`)).data;
    } catch (error) {
      error.api = readApi(error);
      throw error;
    }
  },
  adminList: (params) => get("/api/admin/creators", params),
  adminSuspend: (id, reason) => post(`/api/admin/creators/${id}/suspend`, { reason: reason || undefined }),
  adminReactivate: (id) => post(`/api/admin/creators/${id}/reactivate`),
};
export default creatorServices;
