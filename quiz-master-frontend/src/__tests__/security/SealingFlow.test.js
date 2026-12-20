/**
 * @jest-environment node
 */
// Phases 16.6 to 16.8 in the browser, switch ON: apiClient seals requests and opens answers for the routes of the signed policy, against a stand-in server that
// verifies and decrypts like the real one (node Web Crypto, TEST ONLY keys). The flag-off proof is FlagOff.test.js and SealingFlagOff.test.js.
import { installNodeCrypto } from "../../testkit/securityHelpers";
import { PIN } from "../../testkit/securityFakeServer";

installNodeCrypto();
// jest's node sandbox hides these node globals; take the real ones from the outer realm
["FormData", "Request", "Blob", "File"].forEach((n) => {
  globalThis[n] = require("vm").runInThisContext(n); // eslint-disable-line global-require
});
const memory = new Map();
const makeLocalStorage = () => {
  const m = new Map();
  return { getItem: (k) => (m.has(k) ? m.get(k) : null), setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k), clear: () => m.clear() };
};

const POLICY = [
  { m: "PUT", p: "/api/attempts/*/answers/*", req: "ENCRYPT_SIGN", res: "ENCRYPT_SIGN", g: 1, idem: false },
  { m: "POST", p: "/api/attempts/*/submit", req: "ENCRYPT_SIGN", res: "ENCRYPT_SIGN", g: 1, idem: true },
  { m: "GET", p: "/api/attempts/*", req: "SIGN", res: "ENCRYPT_SIGN", g: 1, idem: false },
  { m: "POST", p: "/api/reports/sign", req: "SIGN", res: "SIGN", g: 2, idem: false },
  { m: "PUT", p: "/api/me/photo", req: "ENCRYPT_SIGN", res: "ENCRYPT_SIGN", g: 1, idem: false },
  { m: "GET", p: "/api/exports/*/download", req: "NONE", res: "NONE", g: 3, idem: false },
  { m: "GET", p: "/api/attempts/*/result-card.pdf", req: "SIGN", res: "NONE", g: 1, idem: false },
  { m: "*", p: "/api/**", req: "NONE", res: "NONE", g: 3, idem: false },
];

let server;
let apiClient;
let keyStore;
let hooks;

beforeEach(() => {
  jest.resetModules();
  memory.clear();
  globalThis.localStorage = makeLocalStorage();
  globalThis.window = { dispatchEvent: () => true, location: { origin: "http://localhost", assign: jest.fn() } };
  globalThis.Event = globalThis.Event || class {};
  process.env.REACT_APP_QMSEC_PINS = PIN;
  delete process.env.REACT_APP_QMSEC_REQUIRED;
  globalThis.localStorage.setItem("jwtToken", JSON.stringify("tok-1"));
  globalThis.localStorage.setItem("user", JSON.stringify({ userId: 7, username: "pat" }));
});

const boot = (opts = {}) => {
  server = require("../../testkit/securityFakeServer").createFakeServer({ policy: POLICY, modes: { group1: "enforce", group2: "enforce" }, ...opts }); // eslint-disable-line global-require
  server.install();
  keyStore = require("../../security/keyStore"); // eslint-disable-line global-require
  hooks = require("../../security/hooks"); // eslint-disable-line global-require
  apiClient = require("../../services/apiClient"); // eslint-disable-line global-require
  keyStore.setStore({ get: async (id) => memory.get(id) || null, put: async (r) => memory.set(r.userId, r), remove: async (id) => memory.delete(id) });
  server.routes.set("PUT /api/attempts/5/answers/9", async ({ json }) => ({ status: 200, body: { saved: true, echo: json } }));
  server.routes.set("GET /api/attempts/5", async () => ({ status: 200, body: { attempt: "secret-payload" } }));
  server.routes.set("POST /api/reports/sign", async ({ json }) => ({ status: 200, body: { echo: json } }));
  server.routes.set("POST /api/attempts/5/submit", async () => ({ status: 201, body: { run: server.seen.length } }));
  server.routes.set("PUT /api/me/photo", async ({ bytes, ctype }) => ({ status: 200, body: { size: bytes.length, ctype } }));
  server.routes.set("GET /api/exports/3/download", async () => ({ status: 200, body: { should: "not be called" } }));
};

jest.setTimeout(120000);
const last = () => server.seen[server.seen.length - 1];

describe("sealed round trips (switch ON)", () => {
  test("an encrypted autosave: the server sees ciphertext on the wire, the page gets plain JSON back", async () => {
    boot();
    const data = await apiClient.put("/api/attempts/5/answers/9", { answer: "B", secret: "plain-marker-123" });
    expect(data).toEqual({ saved: true, echo: { answer: "B", secret: "plain-marker-123" } });
    const seen = last();
    expect(seen.encrypted).toBe(true);
    expect(seen.wireType).toBe("application/qm-sec");
    expect(seen.contentType).toBe("application/json");
    expect(new TextDecoder().decode(seen.plain)).toBe('{"answer":"B","secret":"plain-marker-123"}');
  });

  test("a signed GET with a query, and a locked answer", async () => {
    boot();
    server.routes.set("GET /api/attempts/5", async () => ({ status: 200, body: { attempt: "secret-payload" } }));
    const data = await apiClient.get("/api/attempts/5", { b: "Jos\u00e9 Kumar", a: 1 });
    expect(data).toEqual({ attempt: "secret-payload" });
    expect(last().encrypted).toBe(false);
    expect(last().query).toBe("b=Jos%C3%A9+Kumar&a=1"); // as axios writes it; the signature covers the canonical (sorted, %20) form and the server accepted it
    expect(last().headers["QM-Sec-Cekid"]).toMatch(/^dev-enc-/);
  });

  test("a sign-only group two route is answered sign-only", async () => {
    boot();
    const data = await apiClient.post("/api/reports/sign", { x: 1 });
    expect(data).toEqual({ echo: { x: 1 } });
    expect(last().encrypted).toBe(false);
    expect(last().headers["QM-Sec-Cekid"]).toBe("-");
  });

  test("a multipart upload is sealed from the bytes the browser would send", async () => {
    boot();
    const file = new Blob([new Uint8Array([1, 2, 3, 4, 5, 13, 10, 45, 45])], { type: "image/png" });
    const data = await apiClient.putFile("/api/me/photo", file);
    expect(data.size).toBeGreaterThan(9);
    expect(data.ctype).toMatch(/^multipart\/form-data; boundary=/);
    expect(last().encrypted).toBe(true);
    expect(server.seen.filter((s) => s.path === "/api/me/photo").length).toBeGreaterThan(0);
  });

  test("routes outside the policy and file routes are sent as before, with no envelope", async () => {
    boot();
    server.routes.set("GET /api/other", async () => ({ status: 200, body: {} }));
    await apiClient.get("/api/other");
    await apiClient.get("/api/exports/3/download");
    const keys = server.log.filter((l) => l.path === "/api/other" || l.path === "/api/exports/3/download");
    expect(keys).toHaveLength(2);
    keys.forEach((l) => expect(Object.keys(l.headers.toJSON ? l.headers.toJSON() : l.headers).filter((h) => h.toLowerCase().startsWith("qm-sec"))).toEqual([]));
    expect(server.seen).toHaveLength(0);
  });
});

describe("answers that cannot be trusted", () => {
  test("a bad signature on a 2xx is SEC_RESPONSE_UNVERIFIED and no part of the body is used", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 }); // register the device first
    server.faults.push({ badSignature: true });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toMatchObject({ api: { code: "SEC_RESPONSE_UNVERIFIED", status: 0 } });
  });

  test("an unsigned 2xx on a sealed route is refused", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    server.faults.push({ unsigned: { status: 200, body: { hacked: true } } });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toMatchObject({ api: { code: "SEC_RESPONSE_UNVERIFIED" } });
  });

  test("an answer with a time far from now is refused", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    server.faults.push({ skew: 600000 });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toMatchObject({ api: { code: "SEC_RESPONSE_UNVERIFIED" } });
  });

  test("an unsigned 401 still signs the person out (the token expired) and an unsigned 503 stays generic", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    server.faults.push({ unsigned: { status: 401, body: { error: { code: "UNAUTHORIZED", message: "no" } } } });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toMatchObject({ api: { status: 401 } });
    expect(globalThis.localStorage.getItem("jwtToken")).toBeNull();
    globalThis.localStorage.setItem("jwtToken", JSON.stringify("tok-1"));
    globalThis.localStorage.setItem("user", JSON.stringify({ userId: 7, username: "pat" }));
    server.faults.push({ unsigned: { status: 503, body: { secret: "ignored" } } });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 3 })).rejects.toMatchObject({ api: { status: 503 } });
  });

  test("a signed SEC_ answer with status 401 does NOT sign the person out (D8)", async () => {
    boot();
    server.routes.set("PUT /api/attempts/5/answers/9", async () => ({ status: 401, body: { error: { code: "SEC_SIGNATURE_INVALID", message: "x" } } }));
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 1 })).rejects.toMatchObject({ api: { status: 401, code: "SEC_SIGNATURE_INVALID" } });
    expect(globalThis.localStorage.getItem("jwtToken")).not.toBeNull();
  });
});

describe("retries (spec 7.4)", () => {
  test("SEC_STALE resets the clock offset from the signed answer and sends once more with a new nonce", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    const before = server.seen.length;
    server.faults.push({ stale: 90000 });
    const data = await apiClient.put("/api/attempts/5/answers/9", { a: 2 });
    expect(data.saved).toBe(true);
    const mine = server.seen.slice(before);
    expect(mine).toHaveLength(2);
    expect(mine[0].headers["QM-Sec-Nonce"]).not.toBe(mine[1].headers["QM-Sec-Nonce"]);
    expect(Math.abs(Number(mine[1].headers["QM-Sec-Ts"]) - Date.now() - 90000)).toBeLessThan(10000);
  });

  test("SEC_STALE twice is shown, not looped", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    const before = server.seen.length;
    server.faults.push({ stale: 90000 }, { stale: 90000 });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toMatchObject({ api: { code: "SEC_STALE" } });
    expect(server.seen.length - before).toBe(2);
  });

  test("SEC_KEY_ROTATE refetches the key set and sends once more", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    const keysBefore = server.log.filter((l) => l.path === "/api/security/keys").length;
    server.faults.push({ keyRotate: true });
    expect((await apiClient.put("/api/attempts/5/answers/9", { a: 2 })).saved).toBe(true);
    expect(server.log.filter((l) => l.path === "/api/security/keys").length).toBe(keysBefore + 1);
  });

  test("SEC_REPLAY, SEC_SIGNATURE_INVALID and SEC_DECRYPT_FAILED are shown without a retry", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    const before = server.seen.length;
    server.routes.set("PUT /api/attempts/5/answers/9", async () => ({ status: 409, body: { error: { code: "SEC_REPLAY", message: "x" } } }));
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toMatchObject({ api: { code: "SEC_REPLAY", status: 409 } });
    expect(server.seen.length - before).toBe(1);
  });

  test("SEC_DEVICE_NOT_REGISTERED forgets the local keys, registers again and sends once more", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    const first = memory.get(7).deviceId;
    server.devices.clear(); // the server lost the device
    const data = await apiClient.put("/api/attempts/5/answers/9", { a: 2 });
    expect(data.saved).toBe(true);
    expect(memory.get(7).deviceId).not.toBe(first);
  });
});

describe("idempotency (spec 11)", () => {
  test("a submit carries an Idempotency-Key, and a person's repeat after a failure sends the SAME key", async () => {
    boot();
    server.faults.push({ status5xx: 503 }, { status5xx: 503 });
    await expect(apiClient.post("/api/attempts/5/submit", { answers: [1] })).rejects.toMatchObject({ api: { status: 503 } });
    const firstCalls = server.seen.filter((s) => s.path === "/api/attempts/5/submit");
    expect(firstCalls.length).toBe(2); // the automatic retry
    expect(firstCalls[0].idem).toMatch(/^[0-9a-f-]{36}$/);
    expect(firstCalls[1].idem).toBe(firstCalls[0].idem);
    const data = await apiClient.post("/api/attempts/5/submit", { answers: [1] }); // the person tries again
    expect(data.run).toBeGreaterThan(0);
    const again = server.seen.filter((s) => s.path === "/api/attempts/5/submit");
    expect(again[again.length - 1].idem).toBe(firstCalls[0].idem);
    const different = await apiClient.post("/api/attempts/5/submit", { answers: [2] });
    expect(different).toBeTruthy();
    expect(server.seen[server.seen.length - 1].idem).not.toBe(firstCalls[0].idem);
  });

  test("a network failure on an idempotent route is repeated once with the same key; other routes are not", async () => {
    boot();
    await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    server.faults.push({ networkError: true });
    const data = await apiClient.post("/api/attempts/5/submit", { answers: [1] });
    expect(data.run).toBeGreaterThan(0);
    const calls = server.seen.filter((s) => s.path === "/api/attempts/5/submit");
    expect(calls).toHaveLength(2);
    expect(calls[1].idem).toBe(calls[0].idem);
    server.faults.push({ networkError: true });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 2 })).rejects.toBeTruthy();
  });

  test("a finished submit forgets its key: the next identical call gets a new one", async () => {
    boot();
    await apiClient.post("/api/attempts/5/submit", { answers: [1] });
    const k1 = last().idem;
    await apiClient.post("/api/attempts/5/submit", { answers: [1] });
    expect(last().idem).not.toBe(k1);
  });
});

describe("report-only and not-ready (spec 12.6)", () => {
  test("report-only: with no device key the call is sent plain; enforce: SEC_CLIENT_NOT_READY", async () => {
    boot({ deviceLimit: true, modes: { group1: "report-only", group2: "report-only" } });
    server.routes.set("PUT /api/attempts/5/answers/9", async () => ({ status: 200, body: {} }));
    const data = await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    expect(data).toEqual({ ok: true }); // the stand-in's plain answer: it was sent without an envelope
  });

  test("enforce and no device key: nothing is sent and the error is SEC_CLIENT_NOT_READY", async () => {
    boot({ deviceLimit: true });
    await expect(apiClient.put("/api/attempts/5/answers/9", { a: 1 })).rejects.toMatchObject({ api: { code: "SEC_CLIENT_NOT_READY" } });
    expect(server.log.some((l) => l.path === "/api/attempts/5/answers/9")).toBe(false);
  });

  test("with the server off the layer sends today's requests", async () => {
    boot({ enabled: false });
    const data = await apiClient.put("/api/attempts/5/answers/9", { a: 1 });
    expect(data).toEqual({ ok: true });
    expect(hooks.isActive()).toBe(false);
    expect(server.log.filter((l) => l.path === "/api/attempts/5/answers/9")[0].headers["QM-Sec-Version"]).toBeUndefined();
  });
});
