// Device keys of this browser (spec 9): register, activate and rotate. Loaded on demand by hooks.js, so with the layer off none of this runs.
import axios from "axios";
import { getToken, getUser } from "../lib/session";
import { post } from "../services/apiClient";
import { decode, encode } from "./b64url";
import { popLines, toBytes } from "./canonical";
import { buildSignOnly, verifySignedResponse } from "./envelope";
import * as keySet from "./keySet";
import { getStore } from "./keyStore";
import { clientKeyId, exportSpki, generateEncPair, generateSigPair, oaepDecrypt, pssSign, sha256B64 } from "./webcrypto";

export const ROTATE_BEFORE_MS = 7 * 24 * 3600 * 1000;
const SECURITY_PREFIX = "/api/security/";

/** state: "idle" | "working" | "ready" | "limit" | "error". `data` of "limit" is {limit, active}. */
const device = { state: "idle", deviceId: null, data: null };
const listeners = new Set();
let inflightFor = null;
let inflight = null;

export const deviceState = () => device;
export const subscribeDevice = (fn) => {
  listeners.add(fn);
  return () => listeners.delete(fn);
};
const set = (patch) => {
  Object.assign(device, patch);
  listeners.forEach((fn) => fn(device));
};

/** "Chrome on Windows" style label (1-60 printable characters). */
export const deviceLabel = (ua = typeof navigator !== "undefined" ? navigator.userAgent || "" : "", platform = "") => {
  const browser = /Edg\//.test(ua) ? "Edge" : /OPR\//.test(ua) ? "Opera" : /Firefox\//.test(ua) ? "Firefox" : /Chrome\//.test(ua) ? "Chrome" : /Safari\//.test(ua) ? "Safari" : "Browser";
  const os = /Windows/.test(ua) ? "Windows" : /Android/.test(ua) ? "Android" : /iPhone|iPad|iOS/.test(ua) ? "iOS" : /Mac OS X|Macintosh/.test(ua) ? "macOS" : /Linux/.test(ua) ? "Linux" : platform;
  return (os ? `${browser} on ${os}` : browser).replace(/[^\x20-\x7E]/g, "").slice(0, 60) || "Browser";
};

const apiErrorOf = (error) => {
  const body = error && error.response && error.response.data;
  let parsed = null;
  try {
    const text = typeof body === "string" ? body : body ? new TextDecoder().decode(new Uint8Array(body)) : "";
    parsed = text ? JSON.parse(text).error : null;
  } catch (e) {
    parsed = null;
  }
  return { status: (error && error.response && error.response.status) || 0, code: (parsed && parsed.code) || (error && error.api && error.api.code) || null, data: (parsed && parsed.data) || (error && error.api && error.api.data) || {} };
};

const sealedPost = async ({ url, body, ckid, cekid, signKey, token }) => {
  const bodyBytes = new TextEncoder().encode(JSON.stringify(body));
  const sealed = await buildSignOnly({ method: "POST", url, bodyBytes, contentType: "application/json", ckid, cekid, signKey, offsetMs: keySet.current().offsetMs });
  let res;
  try {
    res = await axios.post(url, sealed.body, {
      headers: { ...sealed.headers, Authorization: `Bearer ${token}` }, responseType: "arraybuffer", transformRequest: [(d) => d], validateStatus: (s) => s >= 200 && s < 300,
    });
  } catch (e) {
    const err = apiErrorOf(e);
    const out = new Error(`device call failed: ${err.code || err.status}`);
    out.sec = err;
    throw out;
  }
  const bytes = new Uint8Array(res.data);
  const ok = await verifySignedResponse({ status: res.status, headers: res.headers, bodyBytes: bytes, remembered: sealed.remembered, pinnedSpki: keySet.current().pinnedSpki, offsetMs: keySet.current().offsetMs });
  if (!ok) {
    const out = new Error("The server's answer could not be verified.");
    out.sec = { status: 0, code: "SEC_RESPONSE_UNVERIFIED", data: {} };
    throw out;
  }
  return JSON.parse(new TextDecoder().decode(bytes));
};

/**
 * 9.2 / 9.3: challenge, new key pairs, proof of possession, registration (or rotation, sealed by the current key), proof of the encryption key, activation.
 * Keys are stored only after activation succeeded.
 */
const provision = async ({ user, token, purpose, current }) => {
  const challenge = await post("/api/security/devices/challenges", { purpose });
  const sigPair = await generateSigPair();
  const encPair = await generateEncPair();
  const sigSpki = await exportSpki(sigPair.publicKey);
  const encSpki = await exportSpki(encPair.publicKey);
  const sigKid = await clientKeyId("sig", sigSpki);
  const encKid = await clientKeyId("enc", encSpki);
  const lines = popLines({
    purpose, challengeId: challenge.challengeId, challenge: challenge.challenge, deviceId: current ? current.deviceId : null,
    sigKid, sigSpkiHash: await sha256B64(sigSpki), encKid, encSpkiHash: await sha256B64(encSpki),
  });
  const popSig = encode(await pssSign(sigPair.privateKey, toBytes(lines)));
  const body = {
    challengeId: challenge.challengeId, label: deviceLabel(), popSig,
    sigKey: { kid: sigKid, alg: "PS256", spki: encode(sigSpki) }, encKey: { kid: encKid, alg: "RSA-OAEP-256", spki: encode(encSpki) },
  };
  let registered;
  if (purpose === "ROTATE") {
    registered = await sealedPost({ url: `/api/security/devices/${current.deviceId}/rotate`, body, ckid: current.sigKid, cekid: null, signKey: current.sigPrivateKey, token });
  } else {
    registered = await post("/api/security/devices", body);
  }
  const secret = await oaepDecrypt(encPair.privateKey, decode(registered.encProof));
  const activated = await sealedPost({
    url: `/api/security/devices/${registered.deviceId}/activate`, body: { encProof: encode(secret) }, ckid: sigKid, cekid: encKid, signKey: sigPair.privateKey, token,
  });
  const record = {
    userId: user.userId, deviceId: registered.deviceId, sigKid, encKid, sigPrivateKey: sigPair.privateKey, encPrivateKey: encPair.privateKey,
    activatedAt: Date.now(), expiresAt: activated.expiresAt ? Date.parse(activated.expiresAt) : Date.now() + 90 * 24 * 3600 * 1000,
  };
  await getStore().put(record);
  return record;
};

const ensureFor = async (user, token) => {
  const st = await keySet.ensure();
  if (st.status !== "on") {
    set({ state: "idle", deviceId: null, data: null });
    return null;
  }
  const store = getStore();
  let rec = await store.get(user.userId);
  if (rec && rec.expiresAt <= Date.now()) {
    await store.remove(user.userId);
    rec = null;
  }
  if (rec && rec.expiresAt - Date.now() > ROTATE_BEFORE_MS) {
    set({ state: "ready", deviceId: rec.deviceId, data: null });
    return rec;
  }
  set({ state: "working" });
  try {
    const next = await provision({ user, token, purpose: rec ? "ROTATE" : "REGISTER", current: rec });
    set({ state: "ready", deviceId: next.deviceId, data: null });
    return next;
  } catch (e) {
    const sec = e.sec || apiErrorOf(e) || {};
    if (rec) {
      set({ state: "ready", deviceId: rec.deviceId, data: null }); // a failed rotation leaves the working key in place
      return rec;
    }
    if (sec.code === "SEC_DEVICE_LIMIT") set({ state: "limit", deviceId: null, data: sec.data || {} });
    else set({ state: "error", deviceId: null, data: { code: sec.code || null } });
    return null;
  }
};

/** Makes sure this browser has an active device key for the signed-in person. One run at a time per sign-in; failures are not retried until `retryDevice`. */
export const ensureDevice = () => {
  const user = getUser();
  const token = getToken();
  if (!user || !token) return Promise.resolve(null);
  const key = `${user.userId}:${token}`;
  if (inflight && inflightFor === key) return inflight;
  inflightFor = key;
  inflight = ensureFor(user, token).catch(() => {
    set({ state: "error", deviceId: null, data: { code: null } });
    return null;
  });
  return inflight;
};

export const retryDevice = () => {
  inflight = null;
  inflightFor = null;
  return ensureDevice();
};

/** The device record of this browser for the signed-in person (or null). Used by the "My devices" page to mark "This device". */
export const currentDeviceId = async () => {
  const user = getUser();
  if (!user) return null;
  try {
    const rec = await getStore().get(user.userId);
    return rec ? rec.deviceId : null;
  } catch (e) {
    return null;
  }
};

export const ensureKeys = () => keySet.ensure().then(() => undefined);

/** Called by hooks.onRequest for every apiClient request while pins are configured. */
export const onRequest = (config) => {
  const url = String((config && config.url) || "");
  if (url.indexOf(SECURITY_PREFIX) !== -1) return;
  keySet
    .ensure()
    .then((st) => (st.status === "on" ? ensureDevice() : null))
    .catch(() => undefined);
};

/** Sign-out: revoke this browser's device (reason=logout) with the token the person just had, then forget the keys. Never throws. */
export const signOutDevice = async (token, userId) => {
  const store = getStore();
  try {
    const rec = await store.get(userId);
    if (rec) {
      try {
        await axios.delete(`/api/security/devices/${encodeURIComponent(rec.deviceId)}?reason=logout`, { headers: { Authorization: `Bearer ${token}` } });
      } catch (e) {
        /* the server also expires the key; local forgetting below is what matters */
      }
      await store.remove(userId);
    }
  } catch (e) {
    /* nothing to forget */
  }
  set({ state: "idle", deviceId: null, data: null });
  inflight = null;
  inflightFor = null;
};
