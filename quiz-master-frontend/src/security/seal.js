// Sealing of apiClient requests and opening of its answers (spec 6.1, 7.2 to 7.4, 11). Loaded on demand by hooks.js, and ONLY when server pins are
// configured (config.js); with nothing configured none of this is ever imported, no cryptography or key storage is touched, and requests are exactly as before.
import axios from "axios";
import { decode } from "./b64url";
import { canonicalPath, canonicalQuery } from "./canonical";
import { ensureDevice, retryDevice } from "./device";
import { buildRequest, openResponse } from "./envelope";
import * as keySet from "./keySet";
import { getStore } from "./keyStore";
import { getUser } from "../lib/session";
import { sha256B64, uuid4 } from "./webcrypto";

const SECURITY_PREFIX = "/api/security/";
const GENERIC = "The server's answer could not be verified. Please try again.";
const IDEM_KEEP_MS = 24 * 3600 * 1000;
const RETRY_DELAY_MS = 300;

// ---------------------------------------------------------------- the policy (spec 12.4)

/** Same grammar as the server: "*" is one non-empty segment, "**" (last position only) is any rest. */
export const patternMatches = (pattern, path) => {
  const pat = pattern.slice(1).split("/");
  const seg = path.slice(1).split("/");
  for (let i = 0; i < pat.length; i++) {
    if (pat[i] === "**") return i === pat.length - 1;
    if (i >= seg.length) return false;
    if (pat[i] === "*") {
      if (seg[i] === "") return false;
    } else if (pat[i] !== seg[i]) return false;
  }
  return pat.length === seg.length;
};

export const matchPolicy = (policy, method, path) => (policy || []).find((e) => (e.m === "*" || e.m === method) && patternMatches(e.p, path)) || null;

// ---------------------------------------------------------------- small helpers

const secError = (code, message) => {
  const e = new Error(message || GENERIC);
  e.api = { message: message || GENERIC, fields: {}, data: {}, status: 0, code };
  e.response = { status: 0, headers: {}, data: { error: { code, message: message || GENERIC } } };
  return e;
};

const plainHeaders = (h) => {
  const out = {};
  if (h && typeof h.toJSON === "function") Object.assign(out, h.toJSON());
  else if (h) Object.assign(out, h);
  return out;
};
const dropHeader = (headers, name) => {
  Object.keys(headers).forEach((k) => {
    if (k.toLowerCase() === name) delete headers[k];
  });
};
const headerOf = (headers, name) => {
  if (!headers) return null;
  if (typeof headers.get === "function") return headers.get(name);
  const lower = name.toLowerCase();
  const key = Object.keys(headers).find((k) => k.toLowerCase() === lower);
  return key ? headers[key] : null;
};

const isFormData = (d) => typeof FormData !== "undefined" && d instanceof FormData;
const isBinary = (d) => d instanceof ArrayBuffer || ArrayBuffer.isView(d);

/** The plaintext bytes and their type, exactly as they will be hashed or encrypted (4.2). null = a body the layer does not seal. */
const plaintextOf = async (config, url) => {
  const d = config.data;
  if (d === undefined || d === null || d === "") return { bytes: new Uint8Array(0), ctype: null };
  if (isFormData(d)) {
    const r = new Request(new URL(url, "http://localhost").toString(), { method: "POST", body: d });
    const ctype = r.headers.get("content-type");
    return { bytes: new Uint8Array(await r.arrayBuffer()), ctype };
  }
  if (isBinary(d)) return null;
  if (typeof d === "string") {
    const ct = String(headerOf(plainHeaders(config.headers), "content-type") || "");
    return /json/i.test(ct) ? { bytes: new TextEncoder().encode(d), ctype: "application/json" } : null;
  }
  return { bytes: new TextEncoder().encode(JSON.stringify(d)), ctype: "application/json" };
};

const urlParts = (full) => {
  const u = new URL(full, typeof window !== "undefined" && window.location && window.location.origin ? window.location.origin : "http://localhost");
  return { path: canonicalPath(u.pathname), query: canonicalQuery(u.search.replace(/^\?/, "")) };
};

// ---------------------------------------------------------------- Idempotency-Key memory (11)
// A person who presses "Submit" again after a failure must send the SAME key; the key is forgotten once the call finished with an answer.

const idemKeys = new Map();
const idemSlot = (method, path, query, bodyHash) => `${method} ${path}?${query} ${bodyHash}`;
const idemKeyFor = (slot) => {
  const now = Date.now();
  idemKeys.forEach((v, k) => {
    if (now - v.at > IDEM_KEEP_MS) idemKeys.delete(k);
  });
  const known = idemKeys.get(slot);
  if (known) return known.key;
  const key = uuid4();
  idemKeys.set(slot, { key, at: now });
  return key;
};
export const forgetIdempotencyKeys = () => idemKeys.clear();

// ---------------------------------------------------------------- request

/**
 * Seals a request when the signed policy lists its route and this browser has a device key. Resolves to the config to send.
 * It never changes a request it does not seal. A request that must be sealed (group enforced) but cannot be rejects with SEC_CLIENT_NOT_READY.
 */
export const prepare = async (config) => {
  if (!config || config.__qmsecSkip) return config;
  const raw = axios.getUri(config);
  if (raw.indexOf(SECURITY_PREFIX) !== -1) return config;
  const st = await keySet.ensure();
  if (st.status !== "on") return config;
  const method = String(config.method || "get").toUpperCase();
  let where;
  try {
    where = urlParts(raw);
  } catch (e) {
    return config; // the server decides about a path it cannot canonicalise
  }
  const entry = matchPolicy(st.policy, method, where.path);
  if (!entry || entry.req === "NONE") return config;
  const enforced = !st.modes || st.modes[`group${entry.g}`] !== "report-only";
  const notReady = (why) => {
    if (enforced) throw secError("SEC_CLIENT_NOT_READY", why || "Secure connection is not ready yet. Please try again in a moment.");
    return config;
  };
  const body = await plaintextOf(config, raw);
  if (!body) return notReady("This request cannot be sent securely.");
  const rec = await ensureDevice();
  if (!rec) return notReady();
  const encrypt = entry.req === "ENCRYPT_SIGN" && body.bytes.length > 0;
  const serverEnc = encrypt ? st.serverEnc.find((k) => k.status === undefined || k.status === "ACTIVE") || st.serverEnc[0] : null;
  if (encrypt && !serverEnc) return notReady();
  let idem = null;
  let bodyHash = null;
  if (entry.idem) {
    bodyHash = await sha256B64(body.bytes);
    idem = config.__qmsecIdem || idemKeyFor(idemSlot(method, where.path, where.query, bodyHash));
  }
  const cekid = entry.res === "ENCRYPT_SIGN" ? rec.encKid : null;
  const built = await buildRequest({
    method, url: raw, bodyBytes: body.bytes, contentType: body.ctype, ckid: rec.sigKid, cekid, signKey: rec.sigPrivateKey, offsetMs: st.offsetMs, encrypt,
    serverEnc: serverEnc ? { kid: serverEnc.kid, spki: decode(serverEnc.spki) } : null, idem,
  });
  const original = { ...config, headers: plainHeaders(config.headers) };
  const headers = plainHeaders(config.headers);
  dropHeader(headers, "content-type");
  Object.assign(headers, built.headers);
  const out = { ...config };
  out.url = raw;
  out.baseURL = undefined;
  out.params = undefined;
  out.paramsSerializer = undefined;
  out.headers = headers;
  out.transformRequest = [(d) => d];
  out.responseType = "arraybuffer";
  out.data = built.body ? built.body.buffer.slice(built.body.byteOffset, built.body.byteOffset + built.body.byteLength) : undefined;
  out.__qmsec = { remembered: built.remembered, entry, enforced, encKey: rec.encPrivateKey, userId: rec.userId, original, idem, slot: idem ? idemSlot(method, where.path, where.query, bodyHash) : null };
  return out;
};

// ---------------------------------------------------------------- response

const toBytes = (data) => {
  if (data === undefined || data === null) return new Uint8Array(0);
  if (typeof data === "string") return new TextEncoder().encode(data);
  if (data instanceof Uint8Array) return data;
  if (ArrayBuffer.isView(data)) return new Uint8Array(data.buffer, data.byteOffset, data.byteLength);
  if (typeof data.byteLength === "number") return new Uint8Array(data);
  return new Uint8Array(0);
};

/** Gives `bytes` the shape the caller asked for (its own responseType). */
const shape = (bytes, ctype, responseType) => {
  const type = responseType || "json";
  if (type === "arraybuffer") return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength);
  if (type === "blob") return new Blob([bytes], { type: ctype || "" });
  const text = new TextDecoder().decode(bytes);
  if (type === "text") return text;
  if (!text) return "";
  if (!ctype || /json/i.test(ctype)) {
    try {
      return JSON.parse(text);
    } catch (e) {
      return text;
    }
  }
  return text;
};

const jsonOf = (bytes) => {
  try {
    return JSON.parse(new TextDecoder().decode(bytes));
  } catch (e) {
    return null;
  }
};

/** 7.3: answers the client accepts without a signature on a protected route. */
const acceptedUnsigned = (status) => status === 401 || status === 403 || status === 400 || status === 413 || status === 429 || status === 502 || status === 503 || status === 504;

/**
 * Opens one answer (success or failure). Resolves to {verified, status, data, ctype, encrypted, sealed}; `data` has the caller's responseType.
 * `unverified: true` means: use none of the body.
 */
const interpret = async (response, ctx, original) => {
  const status = response.status;
  const bytes = toBytes(response.data);
  const rt = original.responseType;
  const sealed = headerOf(response.headers, "QM-Sec-Version") !== null && headerOf(response.headers, "QM-Sec-Version") !== undefined;
  if (!sealed) {
    if (status >= 200 && status < 300) {
      if (ctx.entry.res === "NONE") return { sealed: false, status, data: shape(bytes, headerOf(response.headers, "content-type"), rt), ctype: headerOf(response.headers, "content-type") };
      return { unverified: true };
    }
    if (!acceptedUnsigned(status)) return { unverified: true };
    if (status === 400) {
      const body = jsonOf(bytes);
      if (body && body.error && body.error.code === "SEC_NOT_ENABLED") keySet.ensure({ force: true }).catch(() => undefined); // DG-10
    }
    const body = status === 413 || status === 429 || status >= 500 ? { error: { code: null, message: "The server could not process the request. Please try again." } } : jsonOf(bytes);
    return { sealed: false, status, data: shape(new TextEncoder().encode(JSON.stringify(body === null ? {} : body)), "application/json", rt), ctype: "application/json", rawJson: body };
  }
  const st = keySet.current();
  let opened = await openResponse({ status, headers: response.headers, bodyBytes: bytes, remembered: ctx.remembered, pinnedSpki: st.pinnedSpki, offsetMs: st.offsetMs, encPrivateKey: ctx.encKey });
  if (!opened.ok && opened.reason === "unknown-kid") {
    const fresh = await keySet.ensure({ force: true });
    opened = await openResponse({ status, headers: response.headers, bodyBytes: bytes, remembered: ctx.remembered, pinnedSpki: fresh.pinnedSpki, offsetMs: fresh.offsetMs, encPrivateKey: ctx.encKey });
  }
  if (!opened.ok) return { unverified: true };
  // DG-7: a 2xx with a body on a route whose answer must be locked has to be locked, unless that group is only reporting
  if (status >= 200 && status < 300 && ctx.entry.res === "ENCRYPT_SIGN" && !opened.encrypted && opened.plain.length > 0 && ctx.enforced) return { unverified: true };
  return { sealed: true, status, data: shape(opened.plain, opened.ctype, rt), ctype: opened.ctype, encrypted: opened.encrypted, rawJson: /json/i.test(opened.ctype || "") ? jsonOf(opened.plain) : null };
};

const setHeader = (headers, name, value) => {
  if (!headers) return;
  if (typeof headers.set === "function") headers.set(name, value, true);
  else headers[name] = value;
};

const finish = (ctx) => {
  if (ctx.slot) idemKeys.delete(ctx.slot);
};

/** Success path: verified and decrypted, or a rejection with SEC_RESPONSE_UNVERIFIED. */
export const openSuccess = async (response) => {
  const ctx = response.config.__qmsec;
  const r = await interpret(response, ctx, ctx.original);
  if (r.unverified) throw secError("SEC_RESPONSE_UNVERIFIED", GENERIC);
  response.data = r.data;
  if (r.ctype) setHeader(response.headers, "content-type", r.ctype);
  finish(ctx);
  return response;
};

const wait = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

/**
 * Failure path. Resolves to {retry: Promise} when the request was sent again (7.4), or {error} with the error opened (its response.data is the
 * server's ApiError JSON again, so the existing handling keeps working).
 */
export const openFailure = async (error, again) => {
  const config = error.config;
  const ctx = config.__qmsec;
  const tried = config.__qmsecTried || [];
  const retryWith = async (code, prepareFn) => {
    if (tried.indexOf(code) >= 0) return null;
    if (prepareFn) await prepareFn();
    return { retry: again({ ...ctx.original, __qmsecTried: [...tried, code], __qmsecIdem: ctx.idem }) };
  };
  if (!error.response) {
    // network failure: only idempotent routes are repeated, with the same key and a fresh envelope
    if (ctx.idem) {
      const r = await retryWith("idem", () => wait(RETRY_DELAY_MS));
      if (r) return r;
    }
    return { error };
  }
  const r = await interpret(error.response, ctx, ctx.original);
  if (r.unverified) return { error: secError("SEC_RESPONSE_UNVERIFIED", GENERIC) };
  error.response.data = r.data;
  if (r.ctype) setHeader(error.response.headers, "content-type", r.ctype);
  const body = r.rawJson && r.rawJson.error ? r.rawJson.error : {};
  const status = r.status;
  if (r.sealed) {
    if (body.code === "SEC_STALE" && body.data && Number.isFinite(body.data.serverTime)) {
      const next = await retryWith("SEC_STALE", async () => {
        keySet.current().offsetMs = body.data.serverTime - Date.now();
      });
      if (next) return next;
    }
    if (body.code === "SEC_KEY_ROTATE") {
      const next = await retryWith("SEC_KEY_ROTATE", () => keySet.ensure({ force: true }));
      if (next) return next;
    }
    if (body.code === "SEC_DEVICE_NOT_REGISTERED") {
      const next = await retryWith("SEC_DEVICE_NOT_REGISTERED", async () => {
        const user = getUser();
        if (user) await getStore().remove(user.userId);
        await retryDevice();
      });
      if (next) return next;
    }
  }
  if (ctx.idem && status >= 500) {
    const next = await retryWith("idem", () => wait(RETRY_DELAY_MS));
    if (next) return next;
  }
  if (status < 500) finish(ctx);
  return { error };
};
