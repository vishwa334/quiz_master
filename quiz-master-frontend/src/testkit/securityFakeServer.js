// A small stand-in for the Phase 16.4 backend, driven through an axios adapter. It uses the TEST ONLY server signing key, so a pinned client
// accepts its answers. It verifies the client's proof of possession and seals exactly as the real server does (spec 5, 7, 9).
import axios from "axios";
import { decode, encode } from "../security/b64url";
import { aadBytes, canonicalPath, canonicalQuery, popLines, requestLines, responseLines, toBytes } from "../security/canonical";
import { aesGcmDecrypt, aesGcmEncrypt, oaepDecrypt, oaepEncrypt, pssSign, pssVerifySpki, sha256, sha256B64, uuid4, randomBytes } from "../security/webcrypto";
import { importPrivate, spkiOfPublicPem, vectors } from "./securityHelpers";

export const V = vectors();
export const PIN = `${V.srvSignKid}:${V.srvSignSpkiSha256}`;

const header = (config, name) => {
  const h = config.headers;
  const v = h && typeof h.get === "function" ? h.get(name) : h ? h[name] : undefined;
  return v === undefined || v === null ? null : String(v);
};
export const bytesOf = (data) => (data === undefined || data === null ? new Uint8Array(0) : typeof data === "string" ? new TextEncoder().encode(data) : new Uint8Array(data.buffer ? data.buffer.slice(data.byteOffset, data.byteOffset + data.byteLength) : data));
const matches = (pattern, path) => {
  const pat = pattern.slice(1).split("/");
  const seg = path.slice(1).split("/");
  for (let i = 0; i < pat.length; i++) {
    if (pat[i] === "**") return i === pat.length - 1;
    if (i >= seg.length) return false;
    if (pat[i] === "*" ? seg[i] === "" : pat[i] !== seg[i]) return false;
  }
  return pat.length === seg.length;
};
const pathOf = (config) => new URL(config.url, "http://localhost").pathname;
const queryOf = (config) => new URL(config.url, "http://localhost").search.replace(/^\?/, "");
const cq = (config) => canonicalQuery(queryOf(config));

export const createFakeServer = ({ enabled = true, tamperActivateSignature = false, deviceLimit = false, keysStatus = 200, policy = [], modes = { group1: "report-only", group2: "report-only" }, autosaveSignOnly = false } = {}) => {
  // `routes` (16.6/16.7): "METHOD /path" -> ({json, bytes, ctype, idem, headers}) => {status, body (object|Uint8Array), ctype?}; `faults`: a queue of one-shot faults for the next sealed call
  const server = { log: [], devices: new Map(), challenges: new Map(), tamperActivateSignature, deviceLimit, enabled, keysStatus, policy, modes, autosaveSignOnly, routes: new Map(), faults: [], seen: [], nonces: new Set(), idem: new Map() };
  let signKey = null;
  const serverSignKey = async () => signKey || (signKey = await importPrivate("TEST-ONLY-server-sign.private.pem", { name: "RSA-PSS", hash: "SHA-256" }, ["sign"]));

  const seal = async (config, status, bodyObj, extraHeaders = {}) => {
    const body = new TextEncoder().encode(JSON.stringify(bodyObj));
    const ckid = header(config, "QM-Sec-Ckid");
    const rid = header(config, "QM-Sec-Rid");
    const respId = uuid4();
    const ts = String(Date.now());
    const lines = responseLines({
      alg: "-|-|PS256", kid: V.srvSignKid, ckid, cekid: null, method: config.method.toUpperCase(), path: pathOf(config), query: queryOf(config) ? queryOf(config) : "-", ts, respId, rid, status,
      ctype: "application/json", ekHash: null, iv: null, bodyHash: await sha256B64(body),
    });
    let sig = encode(await pssSign(await serverSignKey(), toBytes(lines)));
    if (extraHeaders.tamper) sig = sig.slice(0, -4) + (sig.slice(-4) === "AAAA" ? "BBBB" : "AAAA");
    return {
      status, statusText: "", config, request: {},
      data: body.buffer.slice(body.byteOffset, body.byteOffset + body.byteLength),
      headers: {
        "qm-sec-version": "qm-sec/1", "qm-sec-alg": "-|-|PS256", "qm-sec-kid": V.srvSignKid, "qm-sec-ckid": ckid || "-", "qm-sec-cekid": "-", "qm-sec-ts": ts, "qm-sec-resp-id": respId,
        "qm-sec-rid": rid || "-", "qm-sec-content-type": "application/json", "qm-sec-sig": sig,
      },
    };
  };
  let encKey = null;
  const serverEncKey = async () => encKey || (encKey = await importPrivate("TEST-ONLY-server-enc.private.pem", { name: "RSA-OAEP", hash: "SHA-256" }, ["decrypt"]));
  const errorOf = (code, extra = {}) => ({ error: { code, message: code, ...extra } });

  /** Seals an answer like ResponseSealer: sign-only, or encrypted to the device's encryption key. */
  const sealAnswer = async (config, ctx, status, body, ctype, encrypt, faults = {}) => {
    const alg = encrypt ? "A256GCM|RSA-OAEP-256|PS256" : "-|-|PS256";
    const respId = uuid4();
    const ts = String(Date.now() + (faults.skew || 0));
    const lines = {
      alg, kid: V.srvSignKid, ckid: ctx.ckid, cekid: encrypt ? ctx.cekid : null, method: config.method.toUpperCase(), path: pathOf(config), query: cq(config), ts, respId, rid: ctx.rid, status,
      ctype: body.length ? ctype : null, ekHash: null, iv: null, bodyHash: "",
    };
    let payload = body;
    let ek = null;
    let iv = null;
    if (encrypt) {
      const aes = randomBytes(32);
      iv = randomBytes(12);
      ek = await oaepEncrypt(ctx.encSpki, aes);
      lines.ekHash = await sha256B64(ek);
      lines.iv = encode(iv);
      payload = await aesGcmEncrypt(aes, iv, aadBytes(responseLines({ ...lines, bodyHash: "-" })), body);
    }
    lines.bodyHash = payload.length ? await sha256B64(payload) : "47DEQpj8HBSa-_TImW-5JCeuQeRkm5NMpJWZG3hSuFU";
    let sig = encode(await pssSign(await serverSignKey(), toBytes(responseLines(lines))));
    if (faults.badSignature) sig = sig.slice(0, -4) + (sig.slice(-4) === "AAAA" ? "BBBB" : "AAAA");
    const headers = {
      "qm-sec-version": "qm-sec/1", "qm-sec-alg": alg, "qm-sec-kid": V.srvSignKid, "qm-sec-ckid": ctx.ckid || "-", "qm-sec-cekid": encrypt ? ctx.cekid : "-", "qm-sec-ts": ts, "qm-sec-resp-id": respId,
      "qm-sec-rid": ctx.rid || "-", "qm-sec-content-type": body.length ? ctype : "-", "qm-sec-sig": sig, "content-type": encrypt ? "application/qm-sec" : ctype || "",
    };
    if (encrypt) {
      headers["qm-sec-ek"] = encode(ek);
      headers["qm-sec-iv"] = encode(iv);
    }
    return { status, statusText: "", config, request: {}, headers, data: payload.buffer.slice(payload.byteOffset, payload.byteOffset + payload.byteLength) };
  };

  /** Verifies and opens a sealed request like ApiSecurityFilter (spec 6.2), runs the route, and seals the answer. */
  const sealedCall = async (config) => {
    const method = config.method.toUpperCase();
    const path = pathOf(config);
    const query = queryOf(config);
    const raw = bytesOf(config.data);
    const ckid = header(config, "QM-Sec-Ckid");
    const cekidHeader = header(config, "QM-Sec-Cekid");
    const rid = header(config, "QM-Sec-Rid");
    const ctx = { ckid, rid, cekid: cekidHeader === "-" ? null : cekidHeader, encSpki: null };
    const fault = server.faults.shift() || {};
    const entry = server.policy.find((e) => (e.m === "*" || e.m === method) && matches(e.p, path));
    const encryptAnswer = !!(entry && entry.res === "ENCRYPT_SIGN" && ctx.cekid);
    const fail = async (status, code, extra) => sealAnswer(config, ctx, status, new TextEncoder().encode(JSON.stringify(errorOf(code, extra))), "application/json", false, fault);
    const dev = Array.from(server.devices.values()).find((d) => d.sigKid === ckid && d.status === "ACTIVE");
    const seen = { method, path, query, headers: config.headers, idem: header(config, "Idempotency-Key"), encrypted: header(config, "QM-Sec-Alg").startsWith("A256GCM"), contentType: header(config, "QM-Sec-Content-Type"), wireType: header(config, "Content-Type") };
    server.seen.push(seen);
    if (fault.status5xx) return plain(config, fault.status5xx, errorOf("BOOM"));
    if (fault.networkError) throw new axios.AxiosError("Network Error", "ERR_NETWORK", config, {});
    if (fault.unsigned) return plain(config, fault.unsigned.status || 200, fault.unsigned.body || { ok: true });
    if (!dev) return fail(403, "SEC_DEVICE_NOT_REGISTERED");
    ctx.encSpki = dev.encSpki;
    const alg = header(config, "QM-Sec-Alg");
    const encrypted = alg.startsWith("A256GCM");
    const ek = encrypted ? header(config, "QM-Sec-Ek") : null;
    const lines = requestLines({
      alg, kid: header(config, "QM-Sec-Kid") === "-" ? null : header(config, "QM-Sec-Kid"), ckid, cekid: ctx.cekid, method, path, query: cq(config), ts: header(config, "QM-Sec-Ts"), nonce: header(config, "QM-Sec-Nonce"), rid,
      idem: header(config, "Idempotency-Key"), ctype: header(config, "QM-Sec-Content-Type") === "-" ? null : header(config, "QM-Sec-Content-Type"), ekHash: encrypted ? await sha256B64(decode(ek)) : null,
      iv: encrypted ? header(config, "QM-Sec-Iv") : null, bodyHash: await sha256B64(raw),
    });
    if (fault.stale) return fail(401, "SEC_STALE", { data: { serverTime: Date.now() + fault.stale } });
    if (fault.keyRotate) return fail(426, "SEC_KEY_ROTATE", { data: { currentKid: V.srvEncKid } });
    if (!(await pssVerifySpki(dev.sigSpki, toBytes(lines), decode(header(config, "QM-Sec-Sig"))))) return fail(401, "SEC_SIGNATURE_INVALID");
    const nonce = header(config, "QM-Sec-Nonce");
    if (server.nonces.has(nonce)) return fail(409, "SEC_REPLAY");
    server.nonces.add(nonce);
    let plainBytes = raw;
    if (encrypted) {
      try {
        const aes = await oaepDecrypt(await serverEncKey(), decode(ek));
        plainBytes = await aesGcmDecrypt(aes, decode(header(config, "QM-Sec-Iv")), aadBytes(lines), raw);
      } catch (e) {
        return fail(400, "SEC_DECRYPT_FAILED");
      }
    }
    seen.plain = plainBytes;
    const idem = header(config, "Idempotency-Key");
    const bodyKey = `${method} ${path}?${query} ${await sha256B64(plainBytes)}`;
    if (idem && server.idem.has(idem)) {
      const stored = server.idem.get(idem);
      if (stored.bodyKey !== bodyKey) return fail(422, "IDEMPOTENCY_KEY_REUSED");
      const res = await sealAnswer(config, ctx, stored.status, stored.body, stored.ctype, encryptAnswer && stored.body.length > 0, fault);
      res.headers["idempotent-replayed"] = "true";
      return res;
    }
    const route = server.routes.get(`${method} ${path}`);
    const out = route ? await route({ json: header(config, "QM-Sec-Content-Type") === "application/json" ? JSON.parse(new TextDecoder().decode(plainBytes) || "null") : null, bytes: plainBytes, ctype: header(config, "QM-Sec-Content-Type"), idem, headers: config.headers }) : { status: 404, body: errorOf("NOT_FOUND") };
    const body = out.body instanceof Uint8Array ? out.body : new TextEncoder().encode(JSON.stringify(out.body));
    const ctype = out.ctype || "application/json";
    if (idem && out.status < 500) server.idem.set(idem, { bodyKey, status: out.status, body, ctype });
    const sealed = await sealAnswer(config, ctx, out.status, body, ctype, encryptAnswer && body.length > 0, fault);
    return sealed;
  };

  const plain = (config, status, obj) => ({ status, statusText: "", config, request: {}, headers: { "content-type": "application/json" }, data: JSON.stringify(obj) });

  const respond = async (config) => {
    const method = config.method.toUpperCase();
    const path = pathOf(config);
    server.log.push({ method, path, query: queryOf(config), headers: config.headers });
    if (method === "GET" && path === "/api/security/keys") {
      if (server.keysStatus !== 200) return plain(config, server.keysStatus, { error: { code: "X" } });
      if (!server.enabled) return plain(config, 200, { protocols: ["qm-sec/1"], enabled: false, serverTime: Date.now(), modes: {}, keys: [], policy: [] });
      const spki = spkiOfPublicPem("TEST-ONLY-server-sign.public.pem");
      return seal(config, 200, {
        protocols: ["qm-sec/1"], enabled: true, serverTime: Date.now(), modes: server.modes, reportOnlyUntil: "2027-01-01", autosaveSignOnly: server.autosaveSignOnly,
        keys: [{ kid: V.srvEncKid, use: "enc", alg: "RSA-OAEP-256", bits: 3072, spki: encode(spkiOfPublicPem("TEST-ONLY-server-enc.public.pem")), status: "ACTIVE" },
          { kid: V.srvSignKid, use: "sig", alg: "PS256", bits: 3072, spki: encode(spki), status: "ACTIVE" }],
        policy: server.policy,
      });
    }
    if (method === "POST" && path === "/api/security/devices/challenges") {
      const id = uuid4();
      const challenge = encode(randomBytes(32));
      server.challenges.set(id, challenge);
      return plain(config, 201, { challengeId: id, challenge, expiresAt: new Date(Date.now() + 300000).toISOString().replace(/\.\d+Z$/, "Z") });
    }
    if (method === "POST" && path === "/api/security/devices") {
      const body = typeof config.data === "string" ? JSON.parse(config.data) : config.data;
      if (server.deviceLimit) return plain(config, 409, { error: { code: "SEC_DEVICE_LIMIT", message: "Too many devices", data: { limit: 10, active: 10 } } });
      const challenge = server.challenges.get(body.challengeId);
      server.challenges.delete(body.challengeId);
      const sigSpki = decode(body.sigKey.spki);
      const encSpki = decode(body.encKey.spki);
      const lines = popLines({ purpose: "REGISTER", challengeId: body.challengeId, challenge, deviceId: null, sigKid: body.sigKey.kid, sigSpkiHash: await sha256B64(sigSpki), encKid: body.encKey.kid, encSpkiHash: await sha256B64(encSpki) });
      if (!challenge || !(await pssVerifySpki(sigSpki, toBytes(lines), decode(body.popSig)))) return plain(config, 400, { error: { code: "SEC_REGISTRATION_INVALID" } });
      const secret = randomBytes(32);
      const deviceId = uuid4();
      server.devices.set(deviceId, { sigKid: body.sigKey.kid, encKid: body.encKey.kid, sigSpki, encSpki, secretHash: await sha256B64(secret), label: body.label, status: "PENDING" });
      return plain(config, 201, { deviceId, status: "PENDING", sigKid: body.sigKey.kid, encKid: body.encKey.kid, encProof: encode(await oaepEncrypt(encSpki, secret)), activateBy: "2026-12-20T10:05:00Z" });
    }
    const m = /^\/api\/security\/devices\/([0-9a-f-]+)\/activate$/.exec(path);
    if (method === "POST" && m) {
      const dev = server.devices.get(m[1]);
      const bodyBytes = bytesOf(config.data);
      if (!dev || header(config, "QM-Sec-Ckid") !== dev.sigKid || header(config, "QM-Sec-Version") !== "qm-sec/1") return plain(config, 403, { error: { code: "SEC_DEVICE_NOT_REGISTERED" } });
      const lines = requestLines({
        alg: header(config, "QM-Sec-Alg"), kid: null, ckid: header(config, "QM-Sec-Ckid"), cekid: header(config, "QM-Sec-Cekid") === "-" ? null : header(config, "QM-Sec-Cekid"), method, path, query: queryOf(config) || "-",
        ts: header(config, "QM-Sec-Ts"), nonce: header(config, "QM-Sec-Nonce"), rid: header(config, "QM-Sec-Rid"), idem: null, ctype: header(config, "QM-Sec-Content-Type"), ekHash: null, iv: null, bodyHash: await sha256B64(bodyBytes),
      });
      if (header(config, "QM-Sec-Cekid") !== dev.encKid || !(await pssVerifySpki(dev.sigSpki, toBytes(lines), decode(header(config, "QM-Sec-Sig"))))) return plain(config, 401, { error: { code: "SEC_SIGNATURE_INVALID" } });
      const proof = JSON.parse(new TextDecoder().decode(bodyBytes)).encProof;
      if ((await sha256B64(decode(proof))) !== dev.secretHash) return plain(config, 400, { error: { code: "SEC_ACTIVATION_INVALID" } });
      dev.status = "ACTIVE";
      return seal(config, 200, { deviceId: m[1], label: dev.label, status: "ACTIVE", sigKid: dev.sigKid, encKid: dev.encKid, expiresAt: new Date(Date.now() + 90 * 86400000).toISOString().replace(/\.\d+Z$/, "Z") },
        { tamper: server.tamperActivateSignature });
    }
    if (method === "DELETE" && /^\/api\/security\/devices\/[0-9a-f-]+$/.test(path)) {
      server.log[server.log.length - 1].revoked = path.split("/").pop();
      return { status: 204, statusText: "", config, request: {}, headers: {}, data: "" };
    }
    if (header(config, "QM-Sec-Version") && server.routes.size > 0) return sealedCall(config);
    return plain(config, 200, { ok: true });
  };

  /** Installs this server as axios's default adapter (axios.create() instances copy it). */
  server.install = () => {
    axios.defaults.adapter = async (config) => {
      const res = await respond(config);
      const ok = config.validateStatus ? config.validateStatus(res.status) : res.status >= 200 && res.status < 300;
      if (ok) return res;
      throw new axios.AxiosError(`Request failed with status code ${res.status}`, "ERR_BAD_REQUEST", config, res.request, res);
    };
  };
  return server;
};
