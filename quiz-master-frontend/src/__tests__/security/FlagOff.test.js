// PROOF OF INERTNESS: with the security layer off, apiClient sends exactly the requests it sent before Phase 16.5, signs the person out on a 401
// exactly as before, and the browser never touches IndexedDB or crypto.subtle. "Off" means: no server key pins configured, OR the server answers
// enabled:false, OR its key set cannot be fetched or verified.
const nodeCrypto = require("crypto");

let touched;
let requests;
let respond;
let axios;
let apiClient;
let hooks;
let session;
let navigated;

const installSpies = () => {
  touched = [];
  const subtle = new Proxy({}, { get: (_t, prop) => { touched.push(`subtle.${String(prop)}`); return jest.fn(); } });
  Object.defineProperty(globalThis, "crypto", {
    configurable: true,
    value: { subtle, getRandomValues: (a) => nodeCrypto.webcrypto.getRandomValues(a) },
  });
  Object.defineProperty(window, "indexedDB", { configurable: true, value: new Proxy({}, { get: (_t, prop) => { touched.push(`indexedDB.${String(prop)}`); return jest.fn(); } }) });
  Object.defineProperty(globalThis, "indexedDB", { configurable: true, value: window.indexedDB });
};

const boot = () => {
  jest.resetModules();
  requests = [];
  navigated = [];
  installSpies();
  localStorage.clear();
  localStorage.setItem("jwtToken", JSON.stringify("tok-1"));
  localStorage.setItem("user", JSON.stringify({ userId: 7, username: "pat" }));
  axios = require("axios"); // eslint-disable-line global-require
  axios.defaults.adapter = async (config) => {
    const h = config.headers;
    requests.push({ method: config.method.toUpperCase(), url: config.url, params: config.params, headers: { ...(typeof h.toJSON === "function" ? h.toJSON() : h) }, data: config.data });
    const res = await respond(config);
    const ok = config.validateStatus ? config.validateStatus(res.status) : res.status >= 200 && res.status < 300;
    const full = { statusText: "", headers: {}, config, request: {}, ...res };
    if (ok) return full;
    throw new axios.AxiosError(`status ${res.status}`, "ERR_BAD_REQUEST", config, {}, full);
  };
  apiClient = require("../../services/apiClient"); // eslint-disable-line global-require
  hooks = require("../../security/hooks"); // eslint-disable-line global-require
  session = require("../../lib/session"); // eslint-disable-line global-require
  apiClient.setApiNavigator((p) => navigated.push(p));
};
const settle = async () => {
  for (let i = 0; i < 10; i++) {
    // eslint-disable-next-line no-await-in-loop
    await new Promise((r) => setTimeout(r, 5));
  }
};
const PIN = "srv-sign-2026-12-01:RtQszPYARQqdSezEqsZDaqoAZpBz_IelDITVPQPg6FE";
afterEach(() => {
  delete process.env.REACT_APP_QMSEC_PINS;
  delete process.env.REACT_APP_QMSEC_REQUIRED;
});

describe("nothing configured (the default build)", () => {
  beforeEach(boot);

  test("a request carries only the bearer token, is the only request, and touches no key storage or crypto", async () => {
    respond = async () => ({ status: 200, data: { ok: true } });
    expect(await apiClient.get("/api/me", { a: 1 })).toEqual({ ok: true });
    await apiClient.post("/api/x", { n: 1 });
    await settle();
    expect(requests.map((r) => `${r.method} ${r.url}`)).toEqual(["GET /api/me", "POST /api/x"]);
    requests.forEach((r) => {
      const names = Object.keys(r.headers).filter((k) => /^qm-sec|^idempotency/i.test(k));
      expect(names).toEqual([]);
      expect(r.headers.Authorization).toBe("Bearer tok-1");
    });
    expect(requests[0].params).toEqual({ a: 1 });
    expect(requests[1].data).toBe(JSON.stringify({ n: 1 }));
    expect(touched).toEqual([]);
    expect(hooks.isActive()).toBe(false);
  });

  test("a 401 signs the person out and goes to /login, even when the code starts with SEC_", async () => {
    respond = async () => ({ status: 401, data: { error: { code: "SEC_STALE", message: "x" } } });
    await expect(apiClient.get("/api/me")).rejects.toBeTruthy();
    expect(localStorage.getItem("jwtToken")).toBeNull();
    expect(navigated).toEqual(["/login"]);
    expect(touched).toEqual([]);
  });

  test("403 PASSWORD_CHANGE_REQUIRED still routes to /change-password", async () => {
    respond = async () => ({ status: 403, data: { error: { code: "PASSWORD_CHANGE_REQUIRED", message: "x" } } });
    await expect(apiClient.get("/api/me")).rejects.toBeTruthy();
    expect(navigated).toEqual(["/change-password"]);
  });

  test("sign-out hook does nothing", async () => {
    respond = async () => ({ status: 200, data: {} });
    hooks.onSignOut();
    await settle();
    expect(requests).toEqual([]);
    expect(touched).toEqual([]);
    expect(await hooks.refresh()).toBeUndefined();
    expect(requests).toEqual([]);
  });
});

describe("pins configured, but the server says the layer is off", () => {
  beforeEach(() => {
    process.env.REACT_APP_QMSEC_PINS = PIN;
    boot();
  });
  const keysOff = (config) => (/\/api\/security\/keys$/.test(config.url) ? { status: 200, data: new TextEncoder().encode(JSON.stringify({ protocols: ["qm-sec/1"], enabled: false, serverTime: Date.now(), modes: {}, keys: [], policy: [] })).buffer } : { status: 200, data: { ok: true } });

  test("one public key-set request, then today's requests; no key storage, no crypto.subtle, no device calls", async () => {
    respond = async (config) => keysOff(config);
    await apiClient.get("/api/me");
    await apiClient.get("/api/me");
    await settle();
    const lines = requests.map((r) => `${r.method} ${r.url}`);
    expect(lines.filter((l) => l === "GET /api/me")).toHaveLength(2);
    expect(lines.filter((l) => l === "GET /api/security/keys")).toHaveLength(1);
    expect(lines.filter((l) => /\/api\/security\/devices/.test(l))).toEqual([]);
    const keysCall = requests.find((r) => /keys$/.test(r.url));
    expect(Object.keys(keysCall.headers).filter((k) => /^qm-sec/i.test(k))).toEqual(["QM-Sec-Rid"]);
    expect(keysCall.headers.Authorization).toBeUndefined();
    requests.filter((r) => r.url === "/api/me").forEach((r) => {
      expect(Object.keys(r.headers).filter((k) => /^qm-sec/i.test(k))).toEqual([]);
      expect(r.headers.Authorization).toBe("Bearer tok-1");
    });
    expect(touched).toEqual([]);
    expect(hooks.isActive()).toBe(false);
  });

  test("a SEC_ 401 still signs the person out while the layer is off", async () => {
    respond = async (config) => (/keys$/.test(config.url) ? keysOff(config) : { status: 401, data: { error: { code: "SEC_REPLAY", message: "x" } } });
    await expect(apiClient.get("/api/me")).rejects.toBeTruthy();
    expect(navigated).toEqual(["/login"]);
    expect(touched).toEqual([]);
  });

  test("sign-out does not revoke anything", async () => {
    respond = async (config) => keysOff(config);
    await apiClient.get("/api/me");
    await settle();
    const before = requests.length;
    hooks.onSignOut();
    await settle();
    expect(requests).toHaveLength(before);
    expect(touched).toEqual([]);
  });

  test("the My devices page explains and calls no device endpoint; no admin menu entry", async () => {
    respond = async (config) => keysOff(config);
    // React and the page must come from the same (reset) module registry
    /* eslint-disable global-require */
    const React = require("react");
    const { createRoot } = require("react-dom/client");
    const { act } = require("react-dom/test-utils");
    const { MemoryRouter } = require("react-router-dom");
    const Page = require("../../pages/account/MyDevicesPage").default;
    /* eslint-enable global-require */
    globalThis.IS_REACT_ACT_ENVIRONMENT = true;
    const host = document.createElement("div");
    document.body.appendChild(host);
    const root = createRoot(host);
    await act(async () => {
      root.render(React.createElement(MemoryRouter, null, React.createElement(Page)));
    });
    await act(async () => {
      await new Promise((r) => setTimeout(r, 30));
    });
    expect(host.textContent).toContain("Secure devices are not turned on");
    act(() => root.unmount());
    host.remove();
    expect(requests.filter((r) => /\/api\/(admin\/)?security\/devices/.test(r.url))).toEqual([]);
    expect(touched).toEqual([]);
  });
});

describe("pins configured, key set cannot be fetched", () => {
  beforeEach(() => {
    process.env.REACT_APP_QMSEC_PINS = PIN;
    boot();
  });

  test.each([false, true])("network failure (required=%s): requests unchanged, nothing stored, nothing registered", async (required) => {
    if (required) process.env.REACT_APP_QMSEC_REQUIRED = "true";
    respond = async (config) => (/keys$/.test(config.url) ? { status: 503, data: "" } : { status: 200, data: { ok: true } });
    expect(await apiClient.get("/api/me")).toEqual({ ok: true });
    await settle();
    expect(requests.filter((r) => /devices/.test(r.url))).toEqual([]);
    expect(requests.find((r) => r.url === "/api/me").headers.Authorization).toBe("Bearer tok-1");
    expect(touched).toEqual([]);
    expect(hooks.isActive()).toBe(false);
  });

  test("a key set that claims enabled but is not signed by a pinned key is ignored", async () => {
    respond = async (config) => (/keys$/.test(config.url)
      ? { status: 200, headers: {}, data: new TextEncoder().encode(JSON.stringify({ enabled: true, serverTime: Date.now(), keys: [{ kid: "srv-sign-2026-12-01", use: "sig", spki: "AAAA" }] })).buffer }
      : { status: 200, data: { ok: true } });
    await apiClient.get("/api/me");
    await settle();
    expect(hooks.isActive()).toBe(false);
    expect(requests.filter((r) => /devices/.test(r.url))).toEqual([]);
    // the one subtle call allowed here is the hash of the (unpinned) key; no IndexedDB, no key generation
    expect(touched.filter((t) => t.startsWith("indexedDB"))).toEqual([]);
    expect(touched.filter((t) => /generateKey|sign$/.test(t))).toEqual([]);
  });
});
