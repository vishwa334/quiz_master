import axios from "axios";
import { clearSession, getToken, updateSession } from "../lib/session";
import { keepsSession, onRequest as securityOnRequest, openFailure, openSuccess, sealRequest } from "../security/hooks";

/**
 * The one HTTP helper for the Phase 3 screens.
 *  - adds the bearer token,
 *  - 401 -> the session is cleared and the person goes to /login,
 *  - 403 PASSWORD_CHANGE_REQUIRED -> the person goes to /change-password,
 *  - every failure carries `error.api = { message, fields, status, code }` for the screens to show.
 * Nothing here logs request or response bodies (they can contain temporary passwords and tokens).
 */
let navigator = (path) => window.location.assign(path);
/** Lets the app route without a full reload (App registers its router navigate here). */
export const setApiNavigator = (fn) => {
  navigator = fn || ((path) => window.location.assign(path));
};

export const readApi = (error, fallback = "Something went wrong. Please try again.") => {
  const body = error && error.response && error.response.data && error.response.data.error;
  const status = error && error.response ? error.response.status : 0;
  if (!body) {
    return { message: status === 0 ? "Cannot reach the server. Check your connection and try again." : fallback, fields: {}, status, code: null };
  }
  return { message: body.message || fallback, fields: body.fields || {}, data: body.data || {}, status, code: body.code || null };
};

let instance = null;
// Built on first use, so importing this module never touches axios (tests that mock axios keep working).
const client = () => {
  if (instance) return instance;
  instance = axios.create();
  instance.interceptors.request.use((config) => {
    const token = getToken();
    if (token) config.headers = { ...(config.headers || {}), Authorization: `Bearer ${token}` };
    securityOnRequest(config); // Phase 16.5: returns at once unless server key pins are configured; never changes the request
    return sealRequest(config); // Phase 16.6: the same config, at once, unless server key pins are configured and the route is on the signed policy
  });
  const failure = (error) => {
    const api = readApi(error);
    error.api = api;
    if (api.status === 401) {
      // D8 (Phase 16.5): a security answer (code SEC_*) is not "signed out" - only while the security layer is on; otherwise exactly as before.
      if (!keepsSession(api)) {
        clearSession();
        navigator("/login");
      }
    } else if (api.status === 403 && api.code === "PASSWORD_CHANGE_REQUIRED") {
      updateSession({ mustChangePassword: true });
      navigator("/change-password");
    }
    return Promise.reject(error);
  };
  instance.interceptors.response.use(
    (res) => openSuccess(res), // Phase 16.7: the same response, at once, unless the request was sealed
    (error) => {
      const opened = openFailure(error, (cfg) => instance.request(cfg));
      if (!opened) return failure(error); // not sealed: exactly as before
      return opened.then((r) => (r.retry ? r.retry : failure(r.error)));
    }
  );
  return instance;
};

/** Query string without empty values. Never put personal data here beyond search text. */
export const withParams = (params) => {
  const clean = {};
  Object.entries(params || {}).forEach(([k, v]) => {
    if (v !== undefined && v !== null && v !== "") clean[k] = v;
  });
  return { params: clean };
};

export const get = async (url, params) => (await client().get(url, withParams(params))).data;
export const post = async (url, body) => (await client().post(url, body === undefined ? {} : body)).data;
export const put = async (url, body) => (await client().put(url, body)).data;
export const patch = async (url, body) => (await client().patch(url, body)).data;
export const del = async (url) => (await client().delete(url)).data;
export const upload = async (url, file) => {
  const form = new FormData();
  form.append("file", file);
  return (await client().post(url, form)).data;
};

/** Multipart PUT (profile photo, college logo): field name "file". */
export const putFile = async (url, file) => {
  const form = new FormData();
  form.append("file", file);
  return (await client().put(url, form)).data;
};

const blobText = (blob) =>
  typeof blob.text === "function"
    ? blob.text()
    : new Promise((resolve) => {
        const r = new FileReader();
        r.onload = () => resolve(String(r.result || ""));
        r.onerror = () => resolve("");
        r.readAsText(blob);
      });

/**
 * File download through the same bearer-token client (never a token in the URL).
 * Resolves to the Blob. Error bodies of a blob request are read back so `error.api` carries the server's message and code.
 */
export const getBlob = async (url) => {
  try {
    return (await client().get(url, { responseType: "blob" })).data;
  } catch (error) {
    const data = error && error.response && error.response.data;
    if (data && typeof data === "object" && typeof data.size === "number") {
      try {
        const body = JSON.parse(await blobText(data));
        error.api = readApi({ response: { status: error.api ? error.api.status : error.response.status, data: body } });
      } catch (e) {
        /* keep the generic message */
      }
    }
    throw error;
  }
};

/** Reads a failed blob request's JSON error body back into `error.api`. */
const readBlobError = async (error) => {
  const data = error && error.response && error.response.data;
  if (data && typeof data === "object" && typeof data.size === "number") {
    try {
      const body = JSON.parse(await blobText(data));
      error.api = readApi({ response: { status: error.api ? error.api.status : error.response.status, data: body } });
    } catch (e) {
      /* keep the generic message */
    }
  }
};

const fileNameOf = (headers) => {
  const h = (headers && (headers["content-disposition"] || headers["Content-Disposition"])) || "";
  const star = /filename\*=UTF-8''([^;]+)/i.exec(h);
  if (star) {
    try {
      return decodeURIComponent(star[1]);
    } catch (e) {
      /* fall through */
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(h);
  return plain ? plain[1] : null;
};

/**
 * A request that answers with a file (200) or with a JSON body (for example 202 = prepared in the background).
 * Resolves to {status, blob, fileName} for a file, or {status, json} for a JSON answer.
 */
export const getFile = async (url, params) => {
  try {
    const res = await client().get(url, { ...withParams(params), responseType: "blob" });
    const type = (res.headers && (res.headers["content-type"] || res.headers["Content-Type"])) || "";
    if (res.status === 202 || /json/i.test(type)) {
      let json = null;
      try {
        json = JSON.parse(await blobText(res.data));
      } catch (e) {
        json = null;
      }
      return { status: res.status, json };
    }
    return { status: res.status, blob: res.data, fileName: fileNameOf(res.headers) };
  } catch (error) {
    await readBlobError(error);
    throw error;
  }
};

const api = { get, post, put, patch, del, upload, putFile, getBlob, getFile, readApi };
export default api;
