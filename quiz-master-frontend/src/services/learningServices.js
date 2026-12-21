import axios from "axios";
import { del, get, getBlob, post, put, readApi } from "./apiClient";
import { getToken } from "../lib/session";

const A = "/api/learning/items";
const ADM = "/api/admin/learning";

const clean = (params) => {
  const out = {};
  Object.entries(params || {}).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== "") out[k] = v;
  });
  return out;
};

/**
 * Reader calls: sent with the login token when there is one (so college and department content shows), and again without it
 * when the token is stale, so a public page never breaks on an old session.
 */
const open = async (url, params) => {
  const token = getToken();
  const send = (withToken) =>
    axios.get(url, { params: clean(params), ...(withToken ? { headers: { Authorization: `Bearer ${token}` } } : {}) });
  try {
    try {
      return (await send(!!token)).data;
    } catch (e) {
      if (token && e && e.response && e.response.status === 401) return (await send(false)).data;
      throw e;
    }
  } catch (error) {
    error.api = readApi(error);
    throw error;
  }
};

/** Multipart PUT with progress (percent 0-100). */
const putWithProgress = async (url, file, onProgress) => {
  const form = new FormData();
  form.append("file", file);
  const token = getToken();
  try {
    return (
      await axios.put(url, form, {
        headers: token ? { Authorization: `Bearer ${token}` } : {},
        onUploadProgress: (e) => onProgress && e && e.total && onProgress(Math.round((e.loaded * 100) / e.total)),
      })
    ).data;
  } catch (error) {
    error.api = readApi(error);
    throw error;
  }
};

/** Tutorials, blogs and PDF notes: author studio, admin review, public reader and member feed. */
const learningServices = {
  // author studio
  create: (body) => post(A, body),
  list: (params) => get(A, params),
  get: (id) => get(`${A}/${id}`),
  save: (id, body) => put(`${A}/${id}`, body),
  remove: (id) => del(`${A}/${id}`),
  submit: (id) => post(`${A}/${id}/submit`),
  publish: (id) => post(`${A}/${id}/publish`),
  unpublish: (id) => post(`${A}/${id}/unpublish`),
  archive: (id) => post(`${A}/${id}/archive`),
  unarchive: (id) => post(`${A}/${id}/unarchive`),
  toDraft: (id) => post(`${A}/${id}/draft`),
  discardRevision: (id) => post(`${A}/${id}/revision/discard`),
  uploadFile: (id, file, onProgress) => putWithProgress(`${A}/${id}/file`, file, onProgress),
  uploadCover: (id, file) => putWithProgress(`${A}/${id}/cover`, file),
  removeCover: (id) => del(`${A}/${id}/cover`),
  /** College-only and department-only covers: fetched with the login token (an image tag cannot send it). */
  coverBlob: (url) => getBlob(url),
  // admin
  reviewQueue: (params) => get(`${ADM}/review`, params),
  adminList: (params) => get(`${ADM}/items`, params),
  adminGet: (id) => get(`${ADM}/items/${id}`),
  approve: (id) => post(`${ADM}/${id}/approve`),
  reject: (id, reason) => post(`${ADM}/${id}/reject`, { reason }),
  takeDown: (id, reason) => post(`${ADM}/${id}/take-down`, { reason }),
  restore: (id) => post(`${ADM}/${id}/restore`),
  getSettings: () => get(`${ADM}/settings`),
  saveSettings: (body) => put(`${ADM}/settings`, body),
  // reader
  publicList: (params) => open("/api/public/learning", params),
  home: () => open("/api/public/learning/home"),
  detail: (kind, slug) => open(`/api/public/learning/${encodeURIComponent(kind)}/${encodeURIComponent(slug)}`),
  feed: (params) => get("/api/learning/feed", params),
  /** The PDF as a Blob. Logged out, a 401 is reported as code LOGIN_REQUIRED without touching the session. */
  download: async (id) => {
    if (getToken()) return getBlob(`${A}/${id}/download`);
    try {
      return (await axios.get(`${A}/${id}/download`, { responseType: "blob" })).data;
    } catch (error) {
      error.api = { ...readApi(error), code: error.response && error.response.status === 401 ? "LOGIN_REQUIRED" : readApi(error).code };
      throw error;
    }
  },
  // college staff images
  listOrgMedia: (params) => get("/api/org/media", params),
  uploadOrgMedia: async (file) => {
    const form = new FormData();
    form.append("file", file);
    const token = getToken();
    try {
      return (await axios.post("/api/org/media", form, { headers: token ? { Authorization: `Bearer ${token}` } : {} })).data;
    } catch (error) {
      error.api = readApi(error);
      throw error;
    }
  },
};
export default learningServices;
