// Loads and verifies the server key set (spec 8.1). Only ever called when server pins are configured (see config.js and hooks.js).
import axios from "axios";
import { decode } from "./b64url";
import { isConfigured, pins, required } from "./config";
import { verifySignedResponse } from "./envelope";
import { sha256B64, uuid4 } from "./webcrypto";
import { setActive } from "./hooks";

export const REFRESH_MS = 6 * 60 * 60 * 1000;
const KEYS_PATH = "/api/security/keys";

/** status: "unknown" (not asked yet) | "off" (server says disabled, or unverifiable and not required) | "on" | "failed" (unverifiable and REACT_APP_QMSEC_REQUIRED=true). */
const state = { status: "unknown", fetchedAt: 0, offsetMs: 0, modes: null, policy: [], serverEnc: [], pinnedSpki: new Map(), reportOnlyUntil: null, autosaveSignOnly: false };
let inflight = null;

export const current = () => state;

const parseBody = (data) => {
  const text = typeof data === "string" ? data : new TextDecoder().decode(new Uint8Array(data));
  return { text, json: JSON.parse(text) };
};

const settle = (status) => {
  state.status = status;
  state.fetchedAt = Date.now();
  if (status !== "on") {
    state.pinnedSpki = new Map();
    state.serverEnc = [];
    state.policy = [];
  }
  setActive(status === "on");
  return state;
};

const fetchOnce = async () => {
  const rid = uuid4();
  let res;
  try {
    res = await axios.get(KEYS_PATH, { responseType: "arraybuffer", headers: { "QM-Sec-Rid": rid }, validateStatus: (s) => s === 200 });
  } catch (e) {
    return settle(required() ? "failed" : "off");
  }
  let json;
  let bodyBytes;
  try {
    bodyBytes = new Uint8Array(res.data);
    json = parseBody(res.data).json;
  } catch (e) {
    return settle(required() ? "failed" : "off");
  }
  // The server answers {enabled:false} unsigned while its switch is off: nothing to verify and no cryptography is touched.
  if (!json || json.enabled !== true) return settle("off");

  const pinned = pins();
  const sigKeys = (json.keys || []).filter((k) => k && k.use === "sig" && pinned.has(k.kid));
  const pinnedSpki = new Map();
  for (const k of sigKeys) {
    try {
      const spki = decode(k.spki);
      if ((await sha256B64(spki)) === pinned.get(k.kid)) pinnedSpki.set(k.kid, spki);
    } catch (e) {
      /* a malformed key is simply not trusted */
    }
  }
  const sentAt = Date.now();
  const offsetMs = Number.isFinite(json.serverTime) ? json.serverTime - sentAt : 0;
  const verified = pinnedSpki.size > 0 && (await verifySignedResponse({
    status: 200, headers: res.headers, bodyBytes, remembered: { rid, method: "GET", path: KEYS_PATH, query: "-", ckid: null, cekid: null }, pinnedSpki, offsetMs,
  }));
  if (!verified) return settle(required() ? "failed" : "off");

  state.offsetMs = offsetMs;
  state.modes = json.modes || null;
  state.policy = Array.isArray(json.policy) ? json.policy : [];
  state.serverEnc = (json.keys || []).filter((k) => k && k.use === "enc");
  state.reportOnlyUntil = json.reportOnlyUntil || null;
  state.autosaveSignOnly = json.autosaveSignOnly === true;
  state.pinnedSpki = pinnedSpki;
  return settle("on");
};

/** One request at a time; a fresh answer (under 6 hours old) is reused unless `force`. */
export const ensure = ({ force = false } = {}) => {
  if (!isConfigured()) return Promise.resolve(state);
  if (!force && state.status !== "unknown" && Date.now() - state.fetchedAt < REFRESH_MS) return Promise.resolve(state);
  if (!inflight) {
    inflight = fetchOnce().finally(() => {
      inflight = null;
    });
  }
  return inflight;
};

/** Test helper: forget everything. */
export const reset = () => {
  state.status = "unknown";
  state.fetchedAt = 0;
  state.offsetMs = 0;
  state.pinnedSpki = new Map();
  state.serverEnc = [];
  state.policy = [];
  inflight = null;
  setActive(false);
};
