/**
 * @jest-environment node
 */
// Registration, activation and sign-out of this browser's device key against a stand-in server, with real Web Crypto (node's) and an in-memory key store.
import { installNodeCrypto } from "../../testkit/securityHelpers";
import { PIN, V } from "../../testkit/securityFakeServer";

installNodeCrypto();
const memory = new Map();
const makeLocalStorage = () => {
  const m = new Map();
  return { getItem: (k) => (m.has(k) ? m.get(k) : null), setItem: (k, v) => m.set(k, String(v)), removeItem: (k) => m.delete(k), clear: () => m.clear() };
};

let hooks;
let device;
let keySet;
let keyStore;
let apiClient;
let server;

const signIn = () => {
  globalThis.localStorage.setItem("jwtToken", JSON.stringify("tok-1"));
  globalThis.localStorage.setItem("user", JSON.stringify({ userId: 7, username: "pat" }));
};
const until = async (fn, ms = 60000) => {
  const end = Date.now() + ms;
  while (Date.now() < end) {
    if (fn()) return;
    // eslint-disable-next-line no-await-in-loop
    await new Promise((r) => setTimeout(r, 25));
  }
  throw new Error("timed out");
};

beforeEach(() => {
  jest.resetModules();
  memory.clear();
  globalThis.localStorage = makeLocalStorage();
  globalThis.window = { dispatchEvent: () => true, location: { origin: "http://localhost", assign: jest.fn() } };
  globalThis.Event = globalThis.Event || class {};
  process.env.REACT_APP_QMSEC_PINS = PIN;
  delete process.env.REACT_APP_QMSEC_REQUIRED;
});

const boot = async (opts) => {
  // everything below is loaded from the SAME module registry, so the stand-in server's adapter sits on the axios that the code under test uses
  server = require("../../testkit/securityFakeServer").createFakeServer(opts); // eslint-disable-line global-require
  server.install();
  keySet = require("../../security/keySet"); // eslint-disable-line global-require
  hooks = require("../../security/hooks"); // eslint-disable-line global-require
  device = require("../../security/device"); // eslint-disable-line global-require
  keyStore = require("../../security/keyStore"); // eslint-disable-line global-require
  apiClient = require("../../services/apiClient"); // eslint-disable-line global-require
  keyStore.setStore({ get: async (id) => memory.get(id) || null, put: async (r) => memory.set(r.userId, r), remove: async (id) => memory.delete(id) });
  signIn();
};

jest.setTimeout(120000);

test("a signed-in request makes the browser verify the key set, register and activate its device, and keep non-exportable keys", async () => {
  await boot();
  await apiClient.get("/api/me");
  await until(() => device.deviceState().state === "ready");

  const paths = server.log.map((l) => `${l.method} ${l.path}`);
  expect(paths).toEqual(expect.arrayContaining(["GET /api/me", "GET /api/security/keys", "POST /api/security/devices/challenges", "POST /api/security/devices"]));
  expect(paths.filter((p) => /\/activate$/.test(p))).toHaveLength(1);
  expect(hooks.isActive()).toBe(true);

  const rec = memory.get(7);
  expect(rec.deviceId).toBe(device.deviceState().deviceId);
  expect(rec.sigPrivateKey.extractable).toBe(false);
  expect(rec.encPrivateKey.extractable).toBe(false);
  expect(rec.sigKid).toMatch(/^dev-sig-[A-Za-z0-9_-]{22}$/);
  expect(rec.encKid).toMatch(/^dev-enc-[A-Za-z0-9_-]{22}$/);
  expect(Object.keys(rec).sort()).toEqual(["activatedAt", "deviceId", "encKid", "encPrivateKey", "expiresAt", "sigKid", "sigPrivateKey", "userId"]);

  // the activation call was a sign-only seal by the new key
  const act = server.log.find((l) => /\/activate$/.test(l.path));
  const hv = (n) => act.headers.get(n);
  expect(hv("QM-Sec-Version")).toBe("qm-sec/1");
  expect(hv("QM-Sec-Alg")).toBe("-|-|PS256");
  expect(hv("QM-Sec-Ckid")).toBe(rec.sigKid);
  expect(hv("QM-Sec-Cekid")).toBe(rec.encKid);
  expect(hv("QM-Sec-Nonce")).toHaveLength(22);

  // an ordinary request is NOT signed or changed in this phase (16.6 does that)
  const me = server.log.find((l) => l.path === "/api/me");
  expect(me.headers.get("QM-Sec-Version")).toBeFalsy();
  expect(me.headers.get("Authorization")).toBe("Bearer tok-1");

  // a second request does not register again
  const before = server.log.length;
  await apiClient.get("/api/me");
  await new Promise((r) => setTimeout(r, 200));
  expect(server.log.slice(before).map((l) => l.path)).toEqual(["/api/me"]);
  expect(memory.size).toBe(1);
});

test("a security answer (401 SEC_*) does not sign the person out while the layer is on, any other 401 still does", async () => {
  await boot();
  const st = await keySet.ensure();
  expect(st.status).toBe("on");
  expect(hooks.isActive()).toBe(true);
  expect(hooks.keepsSession({ status: 401, code: "SEC_STALE" })).toBe(true);
  expect(hooks.keepsSession({ status: 401, code: "TOKEN_EXPIRED" })).toBe(false);
  expect(hooks.keepsSession({ status: 401, code: null })).toBe(false);
  expect(hooks.keepsSession({ status: 403, code: "SEC_DEVICE_NOT_REGISTERED" })).toBe(false);
});

test("an activation answer with a bad signature is refused and no key is stored", async () => {
  await boot({ tamperActivateSignature: true });
  await keySet.ensure();
  await device.ensureDevice();
  expect(device.deviceState().state).toBe("error");
  expect(memory.size).toBe(0);
});

test("the device limit is surfaced as a state, with the numbers", async () => {
  await boot({ deviceLimit: true });
  await keySet.ensure();
  await device.ensureDevice();
  expect(device.deviceState().state).toBe("limit");
  expect(device.deviceState().data).toEqual({ limit: 10, active: 10 });
  expect(memory.size).toBe(0);
});

test("sign-out revokes the device with reason=logout and forgets the keys", async () => {
  await boot();
  await keySet.ensure();
  await device.ensureDevice();
  expect(device.deviceState().state).toBe("ready");
  const id = device.deviceState().deviceId;
  hooks.onSignOut(); // reads the token synchronously
  globalThis.localStorage.clear();
  await until(() => memory.size === 0);
  const del = server.log.find((l) => l.method === "DELETE");
  expect(del.path).toBe(`/api/security/devices/${id}`);
  expect(del.query).toBe("reason=logout");
  expect(del.headers.get("Authorization")).toBe("Bearer tok-1");
  expect(device.deviceState().state).toBe("idle");
});

test("an unverifiable or unsigned key set leaves the layer off (not required) or failed (required), and registers nothing", async () => {
  await boot({ keysStatus: 500 });
  expect((await keySet.ensure()).status).toBe("off");
  expect(hooks.isActive()).toBe(false);
  process.env.REACT_APP_QMSEC_REQUIRED = "true";
  expect((await keySet.ensure({ force: true })).status).toBe("failed");
  expect(hooks.isActive()).toBe(false);
  expect(server.log.map((l) => l.path)).not.toContain("/api/security/devices");
  expect(memory.size).toBe(0);
});

test("a key set whose signing key is not pinned is not trusted", async () => {
  await boot();
  process.env.REACT_APP_QMSEC_PINS = `${V.srvSignKid}:${V.cliSigSpkiSha256}`; // wrong hash for the kid
  expect((await keySet.ensure()).status).toBe("off");
  expect(hooks.isActive()).toBe(false);
});
