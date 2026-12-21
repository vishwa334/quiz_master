import { get, post, put, upload } from "./apiClient";

const base = (page, section) => `/api/admin/site-content/${encodeURIComponent(page)}/${encodeURIComponent(section)}`;

/** Admin website content: drafts, publishing, history, media library. */
const siteContentServices = {
  getPage: (page) => get(`/api/admin/site-content/${encodeURIComponent(page)}`),
  saveDraft: (page, section, content) => put(base(page, section), content),
  publish: (page, section) => post(`${base(page, section)}/publish`),
  history: (page, section, params) => get(`${base(page, section)}/history`, params),
  restore: (page, section, version) => post(`${base(page, section)}/restore/${version}`),
  listMedia: (params) => get("/api/admin/media", params),
  uploadMedia: (file) => upload("/api/admin/media", file),
};
export default siteContentServices;
