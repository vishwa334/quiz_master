// The only part of the browser security layer that apiClient (and a few screens) import. It is tiny and touches nothing:
// no axios, no Web Crypto, no IndexedDB. The heavy modules are loaded on demand, and only when server pins are configured (config.js).
import { getToken, getUser } from "../lib/session";
import { isConfigured } from "./config";

let active = false;
const listeners = new Set();
let loader = () => import("./device");

/** Test seam: replace how the device module is loaded. */
export const setLoader = (fn) => {
  loader = fn;
};

export const isActive = () => active;
export const setActive = (value) => {
  const next = value === true;
  if (next === active) return;
  active = next;
  listeners.forEach((fn) => fn(active));
};
export const subscribe = (fn) => {
  listeners.add(fn);
  return () => listeners.delete(fn);
};

/** Called for every apiClient request. With nothing configured it returns at once. */
export const onRequest = (config) => {
  if (!isConfigured()) return;
  loader()
    .then((m) => m.onRequest(config))
    .catch(() => {
      /* the security layer never breaks a request */
    });
};

/** D8: a 401 whose code starts with SEC_ is a security answer, not "signed out" - but only while the layer is on. */
export const keepsSession = (api) => active && !!api && api.status === 401 && typeof api.code === "string" && api.code.startsWith("SEC_");

/** Sign-out: revoke this browser's device key on the server (reason=logout) and forget it. Does nothing while the layer is off. */
export const onSignOut = () => {
  if (!active) return;
  const token = getToken();
  const user = getUser();
  if (!token || !user) return;
  loader()
    .then((m) => m.signOutDevice(token, user.userId))
    .catch(() => {
      /* sign-out must never fail because of this */
    });
};

/** Asks the server once (used by screens that need to know). No-op when nothing is configured. */
export const refresh = () => {
  if (!isConfigured()) return Promise.resolve();
  return loader().then((m) => m.ensureKeys()).catch(() => undefined);
};
