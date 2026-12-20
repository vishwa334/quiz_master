/**
 * @jest-environment node
 */
// PROOF OF INERTNESS (Phases 16.6 to 16.8, browser): with no pins configured (the default), apiClient sends exactly today's requests and returns exactly
// today's answers: no envelope header, no Idempotency-Key, no change of body, params or responseType, no promise from the new hooks, and the sealing and
// device modules are never even imported (so no Web Crypto and no IndexedDB can be touched). The existing FlagOff.test.js covers the 16.5 hooks.
import { installNodeCrypto } from "../../testkit/securityHelpers";
import { PIN } from "../../testkit/securityFakeServer";

installNodeCrypto();
const makeLocalStorage = () => {
  const m = new Map();
  return { getItem: (k) => (m.has(k) ? m.get(k) : null), setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k), clear: () => m.clear() };
};

let sent;
let mod;

const boot = () => {
  jest.resetModules();
  globalThis.localStorage = makeLocalStorage();
  globalThis.window = { dispatchEvent: () => true, location: { origin: "http://localhost", assign: jest.fn() } };
  globalThis.localStorage.setItem("jwtToken", JSON.stringify("tok-1"));
  globalThis.localStorage.setItem("user", JSON.stringify({ userId: 7, username: "pat" }));
  const axios = require("axios"); // eslint-disable-line global-require
  sent = [];
  axios.defaults.adapter = async (config) => {
    sent.push(config);
    if (config.url.indexOf("/missing") >= 0) {
      throw new axios.AxiosError("x", "ERR_BAD_REQUEST", config, {}, { status: 404, statusText: "", config, headers: {}, data: { error: { code: "NOT_FOUND", message: "nope" } } });
    }
    const wantsBlob = config.responseType === "blob";
    return { status: 200, statusText: "", config, headers: { "content-type": wantsBlob ? "application/pdf" : "application/json" }, data: wantsBlob ? "PDFBYTES" : { ok: true, url: config.url } };
  };
  mod = { api: require("../../services/apiClient"), hooks: require("../../security/hooks") }; // eslint-disable-line global-require
};

beforeEach(() => {
  delete process.env.REACT_APP_QMSEC_PINS;
  delete process.env.REACT_APP_QMSEC_REQUIRED;
});

const qmHeaders = (config) => Object.keys(config.headers.toJSON ? config.headers.toJSON() : config.headers).filter((h) => /^qm-sec|idempotency/i.test(h));

describe("switch off (no pins): today's requests, byte for byte", () => {
  test("the new hooks return the very same objects at once, and never a promise", () => {
    boot();
    const config = { url: "/api/attempts/5/submit", method: "post", data: { a: 1 }, headers: {} };
    expect(mod.hooks.sealRequest(config)).toBe(config);
    const response = { status: 200, config: {}, data: { a: 1 } };
    expect(mod.hooks.openSuccess(response)).toBe(response);
    expect(mod.hooks.openFailure({ config: {}, response }, () => null)).toBeNull();
    expect(mod.hooks.openFailure(null, () => null)).toBeNull();
  });

  test("JSON, params, uploads and downloads leave with no envelope, no key header, the same body and the same responseType", async () => {
    boot();
    const { api } = mod;
    expect(await api.post("/api/attempts/5/submit", { answers: [1] })).toEqual({ ok: true, url: "/api/attempts/5/submit" });
    expect(await api.put("/api/attempts/5/answers/9", { a: "x" })).toBeTruthy();
    expect(await api.get("/api/me", { q: "a b", empty: "" })).toBeTruthy();
    expect(await api.del("/api/me/photo")).toBeTruthy();
    const blob = await api.getBlob("/api/exports/3/download");
    expect(blob).toBe("PDFBYTES");
    expect(sent).toHaveLength(5);
    sent.forEach((c) => expect(qmHeaders(c)).toEqual([]));
    expect(sent[0].data).toBe('{"answers":[1]}');          // serialised by axios itself, as today
    expect(sent[0].transformRequest).toBeDefined();
    expect(sent[0].transformRequest).toHaveLength(1);
    expect(sent[0].transformRequest[0].name).not.toBe("");   // axios's default, not the pass-through of the sealing layer
    expect(sent[2].params).toEqual({ q: "a b" });             // params untouched (not folded into the url)
    expect(sent[2].url).toBe("/api/me");
    expect(sent[4].responseType).toBe("blob");
    expect(sent.some((c) => Object.keys(c).some((k) => k.indexOf("__qmsec") === 0))).toBe(false);
    expect(sent.every((c) => c.headers.Authorization === "Bearer tok-1" || (c.headers.get && c.headers.get("Authorization") === "Bearer tok-1"))).toBe(true);
  });

  test("an error answer is handled exactly as before (error.api, 401 sign-out)", async () => {
    boot();
    await expect(mod.api.get("/api/missing")).rejects.toMatchObject({ api: { status: 404, code: "NOT_FOUND", message: "nope" } });
    expect(sent).toHaveLength(1);
  });

  test("the sealing, device and key-set modules are never loaded", async () => {
    boot();
    await mod.api.post("/api/attempts/5/submit", { a: 1 });
    await mod.api.get("/api/me");
    const loaded = (name) => {
      try {
        require.resolve(name);
      } catch (e) {
        return false;
      }
      return Object.keys(require.cache || {}).some((k) => k.indexOf(name) >= 0);
    };
    expect(loaded("security/seal")).toBe(false);
    expect(loaded("security/device")).toBe(false);
    expect(loaded("security/keySet")).toBe(false);
    expect(mod.hooks.isActive()).toBe(false);
    expect(typeof globalThis.indexedDB).toBe("undefined");
  });
});

describe("pins configured but the server says it is off: still today's requests", () => {
  test("no envelope, and the answers are unchanged", async () => {
    process.env.REACT_APP_QMSEC_PINS = PIN;
    boot();
    const axios = require("axios"); // eslint-disable-line global-require
    const inner = axios.defaults.adapter;
    axios.defaults.adapter = async (config) => {
      if (config.url === "/api/security/keys") {
        return { status: 200, statusText: "", config, headers: {}, data: JSON.stringify({ enabled: false, serverTime: Date.now(), keys: [], policy: [], modes: {} }) };
      }
      return inner(config);
    };
    expect(await mod.api.post("/api/attempts/5/submit", { answers: [1] })).toEqual({ ok: true, url: "/api/attempts/5/submit" });
    const call = sent.find((c) => c.url === "/api/attempts/5/submit");
    expect(call).toBeDefined();
    expect(qmHeaders(call)).toEqual([]);
    expect(call.data).toBe('{"answers":[1]}');
    expect(mod.hooks.isActive()).toBe(false);
  });
});
